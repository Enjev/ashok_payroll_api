package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.response.tams.AttendanceDecideResponse;
import com.jeevantech.payroll.dto.response.tams.OvertimeApprovalRowResponse;
import com.jeevantech.payroll.dto.response.tams.OvertimeResponse;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The Overtime Approvals queue, built on the server.
 *
 * <p>Overtime reaches the screen from two places: overtime requests (employee-raised, manual, or
 * raised by an attendance correction) and attendance corrections that carry overtime but have no
 * request yet. A day can show up in both, and a day can carry several correction flags that each
 * snapshot the same minutes. This service reads both sources, applies the filters, and settles
 * each employee-day into one row, so the screen makes one call per tab and holds no merge logic.
 */
@Service
@RequiredArgsConstructor
public class OvertimeApprovalQueueService {

    private static final BigDecimal CORRECTION_MULTIPLIER = new BigDecimal("1.5");
    private static final Pattern OT_FLAG = Pattern.compile("^OT[_ ]|OVERTIME", Pattern.CASE_INSENSITIVE);

    private final OvertimeService overtimeService;
    private final AttendanceDecideService decideService;
    private final EmpMasterRepository empMasterRepository;

    /** What to show: the date window and the optional employee filters. */
    public record Filter(LocalDate startDate, LocalDate endDate, String search, Integer branchId,
                         Integer divisionId, Integer departmentId, Integer designationId, Integer categoryId,
                         String gender, Integer accommodationId) {
    }

    /** Who is asking, and how much of the queue they may see. */
    public record Viewer(String approverEmpNo, boolean seesAllOvertime, boolean seesCorrections) {
    }

    // ═════════════════════════════ Pending ═════════════════════════════

    @Transactional(readOnly = true)
    public List<OvertimeApprovalRowResponse> pending(Filter f, Viewer viewer) {
        List<OvertimeResponse> requests = viewer.seesAllOvertime()
                ? overtimeService.getAllPendingApprovals()
                : overtimeService.getPendingApprovals(viewer.approverEmpNo());
        List<OvertimeApprovalRowResponse> requestRows = requests.stream()
                .map(this::fromRequest)
                .filter(r -> matches(r, f))
                .collect(Collectors.toList());

        List<OvertimeApprovalRowResponse> correctionRows = new ArrayList<>();
        if (viewer.seesCorrections()) {
            // Corrections still awaiting a decision that carry overtime, plus decided ones whose
            // overtime request is still waiting on an approver.
            List<AttendanceDecideResponse> undecided = decideService.getPendingRecords(f.startDate(), f.endDate(),
                    f.search(), f.branchId(), f.divisionId(), f.departmentId(), f.designationId(), f.categoryId())
                    .stream().filter(this::carriesOvertime).toList();
            List<AttendanceDecideResponse> decidedAwaitingOt = decideService.getHistoryRecords(f.startDate(),
                    f.endDate(), f.search(), f.branchId(), f.divisionId(), f.departmentId(), f.designationId(),
                    f.categoryId(), true).stream().filter(r -> "PENDING".equals(r.getOtApprovalStatus())).toList();

            Set<Long> seen = new HashSet<>();
            for (AttendanceDecideResponse r : concat(undecided, decidedAwaitingOt)) {
                if (seen.add(r.getDecideId())) correctionRows.add(fromCorrection(r, true));
            }
        }

        return settle(requestRows, applyEmployeeFilters(collapse(correctionRows), f));
    }

    // ═════════════════════════════ History ═════════════════════════════

    @Transactional(readOnly = true)
    public List<OvertimeApprovalRowResponse> history(Filter f, Viewer viewer) {
        List<OvertimeResponse> requests = viewer.seesAllOvertime()
                ? overtimeService.getAllApprovalHistory()
                : overtimeService.getAllApprovals(viewer.approverEmpNo());
        List<OvertimeApprovalRowResponse> requestRows = requests.stream()
                .map(this::fromRequest)
                .filter(r -> matches(r, f))
                .collect(Collectors.toList());

        List<OvertimeApprovalRowResponse> correctionRows = new ArrayList<>();
        if (viewer.seesCorrections()) {
            for (AttendanceDecideResponse r : decideService.getHistoryRecords(f.startDate(), f.endDate(), f.search(),
                    f.branchId(), f.divisionId(), f.departmentId(), f.designationId(), f.categoryId(), true)) {
                if (!decidedOvertime(r)) continue;
                OvertimeApprovalRowResponse row = fromCorrection(r, false);
                // An approved correction that left no overtime has nothing to pay or approve.
                if (!"REJECTED".equals(row.getStatus()) && row.getOtMinutes() <= 0) continue;
                correctionRows.add(row);
            }
        }

        return settle(requestRows, applyEmployeeFilters(collapse(correctionRows), f));
    }

    // ═════════════════════════════ Row building ═════════════════════════════

    private OvertimeApprovalRowResponse fromRequest(OvertimeResponse o) {
        return OvertimeApprovalRowResponse.builder()
                .key(String.valueOf(o.getOvertimeId()))
                .overtimeId(o.getOvertimeId())
                // Acted on through the overtime endpoints, whatever raised it.
                .otRequestId(o.getOvertimeId())
                .empNo(o.getEmpNo())
                .empName(o.getEmpName())
                .shift(o.getShift())
                .overtimeDate(o.getOvertimeDate())
                .otStartTime(o.getOtStartTime())
                .otEndTime(o.getOtEndTime())
                .otMinutes(o.getOtMinutes() != null ? o.getOtMinutes() : 0)
                .otRateMultiplier(o.getOtRateMultiplier())
                .comments(o.getComments())
                .reason(o.getReason())
                .status(o.getStatus())
                .source(o.getSource() != null ? o.getSource() : "EMPLOYEE_REQUEST")
                .createdDateTime(o.getCreatedDateTime() != null ? o.getCreatedDateTime().toString() : null)
                .branchId(o.getBranchId())
                .divisionId(o.getDivisionId())
                .departmentId(o.getDepartmentId())
                .designationId(o.getDesignationId())
                .salaryCategoryId(o.getSalaryCategoryId())
                .gender(o.getGender())
                .accommodationId(o.getAccommodationId())
                .build();
    }

    /** A correction row. {@code awaitingDecision} is the pending tab, which shows undecided minutes. */
    private OvertimeApprovalRowResponse fromCorrection(AttendanceDecideResponse r, boolean awaitingDecision) {
        var inTime = r.getDecidedInTime() != null ? r.getDecidedInTime() : r.getOriginalInTime();
        var outTime = r.getDecidedOutTime() != null ? r.getDecidedOutTime() : r.getOriginalOutTime();
        boolean otFlag = "OT_ABOVE_THRESHOLD".equals(r.getFlagType());

        int minutes;
        String status;
        String comments;
        String reason;
        Long otRequestId = null;
        if (awaitingDecision) {
            minutes = r.getDecidedOtMins() != null ? r.getDecidedOtMins() : orZero(r.getOriginalOtMins());
            status = "OT Above Threshold";
            reason = "OT Above Threshold";
            comments = firstNonBlank(r.getAdminRemarks(), otFlag ? "OT Above Threshold" : r.getFlagType(),
                    "OT Above Threshold");
            if ("PENDING".equals(r.getOtApprovalStatus()) && !"PENDING".equals(r.getDecision())
                    && !"EDITED".equals(r.getDecision())) {
                otRequestId = r.getOtRequestId();
            }
        } else {
            int approved = orZero(r.getOtApprovedMins());
            minutes = approved > 0 ? approved
                    : (r.getDecidedOtMins() != null ? r.getDecidedOtMins() : orZero(r.getOriginalOtMins()));
            boolean rejected = "REJECTED".equals(r.getOtApprovalStatus()) || "REJECTED".equals(r.getDecision());
            status = rejected ? "REJECTED" : "APPROVED";
            comments = firstNonBlank(r.getAdminRemarks(), rejected ? "Rejected" : "Approved");
            reason = otFlag ? "OT Above Threshold" : firstNonBlank(r.getFlagType(), "Overtime");
        }

        return OvertimeApprovalRowResponse.builder()
                .key("decide_" + (awaitingDecision ? "" : "hist_") + r.getDecideId())
                .overtimeId(r.getDecideId())
                .decideId(r.getDecideId())
                .otRequestId(otRequestId)
                .empNo(r.getEmpNo())
                .empName(r.getEmpName())
                .shift(r.getShiftName())
                .overtimeDate(r.getAttendDate())
                .otStartTime(inTime)
                .otEndTime(outTime)
                .otMinutes(minutes)
                .otRateMultiplier(CORRECTION_MULTIPLIER)
                .comments(comments)
                .reason(reason)
                .status(status)
                .source("ATTENDANCE_CORRECTION")
                .flagType(r.getFlagType())
                .createdDateTime(r.getAttendDate() != null ? r.getAttendDate().toString() : null)
                .branchId(r.getBranchId())
                .build();
    }

    // ═════════════════════════════ Which corrections belong ═════════════════════════════

    /** An undecided correction belongs when its flag is an overtime flag or it holds an hour or more of overtime. */
    private boolean carriesOvertime(AttendanceDecideResponse r) {
        String flag = r.getFlagType();
        return "OT_ABOVE_THRESHOLD".equals(flag) || "OT Above Threshold".equals(flag)
                || (flag != null && flag.toUpperCase().contains("OT"))
                || orZero(r.getOriginalOtMins()) >= 60 || orZero(r.getDecidedOtMins()) >= 60;
    }

    /** A decided correction belongs in history when its overtime was approved or rejected. */
    private boolean decidedOvertime(AttendanceDecideResponse r) {
        String ot = r.getOtApprovalStatus();
        boolean settled = "APPROVED".equals(ot) || "REJECTED".equals(ot)
                || ("APPROVED".equals(r.getDecision())
                        && ("OT_ABOVE_THRESHOLD".equals(r.getFlagType()) || orZero(r.getOriginalOtMins()) >= 60));
        return settled && !"PENDING".equals(ot);
    }

    // ═════════════════════════════ One row per employee-day ═════════════════════════════

    /**
     * One correction row per employee, day and shift. A day can carry several flags (LATE_IN beside
     * OT_ABOVE_THRESHOLD) and each snapshots the same overtime, so listing every flag would show the
     * same minutes twice. The overtime flag is the one to act on; with none, the first stays.
     */
    private List<OvertimeApprovalRowResponse> collapse(List<OvertimeApprovalRowResponse> rows) {
        Map<String, OvertimeApprovalRowResponse> byDay = new LinkedHashMap<>();
        for (OvertimeApprovalRowResponse r : rows) {
            String key = r.getEmpNo() + "|" + r.getOvertimeDate() + "|" + normalizeShift(r.getShift());
            OvertimeApprovalRowResponse kept = byDay.get(key);
            if (kept == null || (!isOtFlag(kept.getFlagType()) && isOtFlag(r.getFlagType()))) {
                byDay.put(key, r);
            }
        }
        return new ArrayList<>(byDay.values());
    }

    /**
     * A correction shows up twice: as the overtime request and as the attendance decision that raised
     * it. The request is the item that can still be acted on, so it wins; the correction row stays only
     * when no request exists for that employee-day-shift. A blank shift on either side matches on
     * employee and day alone.
     */
    private List<OvertimeApprovalRowResponse> settle(List<OvertimeApprovalRowResponse> requests,
                                                      List<OvertimeApprovalRowResponse> corrections) {
        Map<String, List<OvertimeApprovalRowResponse>> requestsByDay = new HashMap<>();
        for (OvertimeApprovalRowResponse r : requests) {
            requestsByDay.computeIfAbsent(r.getEmpNo() + "|" + r.getOvertimeDate(), k -> new ArrayList<>()).add(r);
        }

        List<OvertimeApprovalRowResponse> out = new ArrayList<>(requests);
        Set<Long> seenRequestIds = new HashSet<>();
        for (OvertimeApprovalRowResponse c : corrections) {
            boolean covered = requestsByDay.getOrDefault(c.getEmpNo() + "|" + c.getOvertimeDate(), List.of())
                    .stream().anyMatch(o -> {
                        String a = normalizeShift(o.getShift());
                        String b = normalizeShift(c.getShift());
                        return a.isEmpty() || b.isEmpty() || a.equals(b);
                    });
            if (covered) continue;

            // Several flags on one day point at the same overtime request; show it once.
            if (c.getOtRequestId() != null && !seenRequestIds.add(c.getOtRequestId())) continue;
            out.add(c);
        }
        return out;
    }

    // ═════════════════════════════ Filters ═════════════════════════════

    /** Filters on an overtime request row; the corrections are filtered by their own query. */
    private boolean matches(OvertimeApprovalRowResponse r, Filter f) {
        if (r.getOvertimeDate() == null) return false;
        if (f.startDate() != null && r.getOvertimeDate().isBefore(f.startDate())) return false;
        if (f.endDate() != null && r.getOvertimeDate().isAfter(f.endDate())) return false;

        if (f.search() != null && !f.search().isBlank()) {
            String q = f.search().trim().toLowerCase();
            boolean hit = (r.getEmpNo() != null && r.getEmpNo().toLowerCase().contains(q))
                    || (r.getEmpName() != null && r.getEmpName().toLowerCase().contains(q));
            if (!hit) return false;
        }
        return equalsIfSet(f.branchId(), r.getBranchId())
                && equalsIfSet(f.divisionId(), r.getDivisionId())
                && equalsIfSet(f.departmentId(), r.getDepartmentId())
                && equalsIfSet(f.designationId(), r.getDesignationId())
                && equalsIfSet(f.categoryId(), r.getSalaryCategoryId())
                && equalsIfSet(f.accommodationId(), r.getAccommodationId())
                && (f.gender() == null || f.gender().isBlank()
                        || (r.getGender() != null && r.getGender().equalsIgnoreCase(f.gender())));
    }

    /**
     * Gender and accommodation are not part of the correction query, so they are checked here from
     * the employee record, in one lookup for the whole list, and only when one is chosen.
     */
    private List<OvertimeApprovalRowResponse> applyEmployeeFilters(List<OvertimeApprovalRowResponse> rows, Filter f) {
        boolean byGender = f.gender() != null && !f.gender().isBlank();
        boolean byAccommodation = f.accommodationId() != null;
        if ((!byGender && !byAccommodation) || rows.isEmpty()) return rows;

        Set<String> empNos = rows.stream().map(OvertimeApprovalRowResponse::getEmpNo).collect(Collectors.toSet());
        Map<String, EmpMaster> employees = empMasterRepository.findAllById(empNos).stream()
                .collect(Collectors.toMap(EmpMaster::getEmpNo, e -> e, (a, b) -> a));

        return rows.stream().filter(r -> {
            EmpMaster e = employees.get(r.getEmpNo());
            if (e == null) return false;
            if (byGender && (e.getGender() == null || !e.getGender().equalsIgnoreCase(f.gender()))) return false;
            if (byAccommodation) {
                var jd = e.getJobDetail();
                Integer accommodation = jd != null && jd.getAccommodation() != null
                        ? jd.getAccommodation().getLookupId() : null;
                return f.accommodationId().equals(accommodation);
            }
            return true;
        }).collect(Collectors.toList());
    }

    // ═════════════════════════════ Helpers ═════════════════════════════

    private static boolean equalsIfSet(Integer wanted, Integer actual) {
        return wanted == null || wanted.equals(actual);
    }

    private static boolean isOtFlag(String flag) {
        return flag != null && OT_FLAG.matcher(flag).find();
    }

    private static String normalizeShift(String shift) {
        String v = shift == null ? "" : shift.trim().toLowerCase();
        return "-".equals(v) ? "" : v;
    }

    private static int orZero(Integer v) {
        return v != null ? v : 0;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v;
        }
        return null;
    }

    private static <T> List<T> concat(Collection<T> a, Collection<T> b) {
        List<T> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }
}
