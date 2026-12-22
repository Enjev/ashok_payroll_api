package com.jeevantech.payroll.service.report.impl;

import com.jeevantech.payroll.dto.response.report.AbsenteeismReportResponse;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.service.report.AbsenteeismReportService;
import com.jeevantech.payroll.service.report.GotenbergReportRenderer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Production-level implementation of the Attendance and Exception Report.
 *
 * Optimised two-step fetch strategy (replaces the previous single heavy @EntityGraph):
 *
 * Step 1 — {@code EmpJobDetailRepository.findQualifyingEmpNos}
 *   Queries only {@code emp_job_detail} + small lookup tables.
 *   Applies all dimension filters (branch, salaryCategory, division, department,
 *   designation) and returns a list of matching emp_no strings.
 *   Typically completes in < 5 ms even for 1 000+ employees.
 *
 * Step 2 — {@code EmpAttendDailySummaryRepository.findReportRowsByEmpNosAndDateRange}
 *   Queries {@code emp_attend_daily_summary} with {@code emp_no IN (:empNos)}
 *   and the date range, hitting the composite index
 *   {@code idx_summary_emp_date_range(emp_no, attend_date)}.
 *   Returns a lightweight {@code Object[]} projection — no full entities,
 *   no Hibernate dirty-checking overhead, no unused columns crossing the network.
 *
 * All business logic (streak computation, late/early detection) is identical to
 * the previous implementation; only the data-access layer changed.
 *
 * Absence streak rule: WEEK_OFF and HOLIDAY days are transparent.
 * They do not break a consecutive absence streak, nor are they counted as absent.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AbsenteeismReportServiceImpl implements AbsenteeismReportService {

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE;

    /** Statuses that are skipped (transparent) in streak logic. */
    private static final Set<String> NEUTRAL_STATUSES = Set.of("WEEK_OFF", "WEEKOFF", "HOLIDAY");

    private final EmpAttendDailySummaryRepository summaryRepo;
    private final EmpJobDetailRepository           jobDetailRepo;
    private final GotenbergReportRenderer          gotenbergReportRenderer;
    private final SpringTemplateEngine             templateEngine;

    // -----------------------------------------------------------------------
    // Lightweight row record — wraps the Object[] projection returned by Step 2.
    // Indices match the JPQL SELECT order documented in the repository query.
    // -----------------------------------------------------------------------

    private record AttendRow(
            String    empNo,
            String    empName,
            LocalDate attendDate,
            String    status,
            Boolean   isLateEntry,
            Boolean   isEarlyExit,
            LocalTime firstInTime,
            LocalTime lastOutTime,
            Integer   shiftId,
            String    shiftName,
            LocalTime shiftStartTime,
            LocalTime shiftEndTime,
            Integer   earlyInMins,
            Integer   lateOutMins,
            String    branchName,
            String    categoryName,
            String    divisionName,
            String    departmentName,
            String    designationName
    ) {
        static AttendRow from(Object[] r) {
            return new AttendRow(
                    (String)    r[0],
                    (String)    r[1],
                    (LocalDate) r[2],
                    (String)    r[3],
                    (Boolean)   r[4],
                    (Boolean)   r[5],
                    (LocalTime) r[6],
                    (LocalTime) r[7],
                    (Integer)   r[8],
                    (String)    r[9],
                    (LocalTime) r[10],
                    (LocalTime) r[11],
                    (Integer)   r[12],
                    (Integer)   r[13],
                    (String)    r[14],
                    (String)    r[15],
                    (String)    r[16],
                    (String)    r[17],
                    (String)    r[18]
            );
        }
    }

    // -----------------------------------------------------------------------
    // Public API -- paginated (used by the REST endpoint)
    // -----------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public Page<AbsenteeismReportResponse> getReport(
            String queryType,
            LocalDate startDate,
            LocalDate endDate,
            int threshold,
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer designationId,
            Integer categoryId,
            Integer shiftId,
            String searchTerm,
            Pageable pageable) {

        List<AbsenteeismReportResponse> all = computeAll(
                queryType, startDate, endDate, threshold,
                branchId, divisionId, departmentId, designationId, categoryId, shiftId, searchTerm);

        int total     = all.size();
        int fromIndex = (int) pageable.getOffset();
        int toIndex   = Math.min(fromIndex + pageable.getPageSize(), total);

        List<AbsenteeismReportResponse> pageContent =
                (fromIndex >= total) ? Collections.emptyList() : all.subList(fromIndex, toIndex);

        return new PageImpl<>(pageContent, pageable, total);
    }

    // -----------------------------------------------------------------------
    // Public API -- unpaginated (used by PDF/Excel export)
    // -----------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public List<AbsenteeismReportResponse> getReportAll(
            String queryType,
            LocalDate startDate,
            LocalDate endDate,
            int threshold,
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer designationId,
            Integer categoryId,
            Integer shiftId,
            String searchTerm) {

        return computeAll(queryType, startDate, endDate, threshold,
                branchId, divisionId, departmentId, designationId, categoryId, shiftId, searchTerm);
    }

    // -----------------------------------------------------------------------
    // Core computation (shared by both public methods)
    // -----------------------------------------------------------------------

    private List<AbsenteeismReportResponse> computeAll(
            String queryType,
            LocalDate startDate,
            LocalDate endDate,
            int threshold,
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer designationId,
            Integer categoryId,
            Integer shiftId,
            String searchTerm) {

        // 1. Normalise inputs
        if (startDate == null) startDate = LocalDate.now();
        if (endDate   == null) endDate   = startDate;
        if (startDate.isAfter(endDate)) {
            LocalDate tmp = startDate; startDate = endDate; endDate = tmp;
        }

        final String qt               = (queryType == null ? "CONTINUOUS" : queryType.trim().toUpperCase(Locale.ROOT));
        final int    effectiveThreshold = isAbsenceType(qt) ? Math.max(1, threshold) : 1;

        log.info("[AbsenteeismReport] type={} range=[{},{}] threshold={} filters: branch={} div={} dept={} desg={} cat={} shift={}",
                qt, startDate, endDate, effectiveThreshold,
                branchId, divisionId, departmentId, designationId, categoryId, shiftId, searchTerm);

        // ── Step 1: resolve qualifying employee IDs ──────────────────────────
        long t1 = System.currentTimeMillis();
        List<String> empNos = jobDetailRepo.findQualifyingEmpNos(
                branchId, categoryId, divisionId, departmentId, designationId,
                toSearchPattern(searchTerm));

        if (empNos.isEmpty()) {
            log.info("[AbsenteeismReport] No employees match the dimension filters — returning empty.");
            return Collections.emptyList();
        }
        log.info("[AbsenteeismReport] Step 1: {} qualifying employees in {} ms",
                empNos.size(), System.currentTimeMillis() - t1);

        // ── Step 2: fetch only the attendance rows for those employees ────────
        long t2 = System.currentTimeMillis();
        List<Object[]> rawRows = summaryRepo.findReportRowsByEmpNosAndDateRange(
                empNos, startDate, endDate, shiftId);

        List<AttendRow> rows = rawRows.stream()
                .map(AttendRow::from)
                .collect(Collectors.toList());
        log.info("[AbsenteeismReport] Step 2: {} attendance rows in {} ms",
                rows.size(), System.currentTimeMillis() - t2);

        // 3. Group by employee (LinkedHashMap preserves empNo order from query)
        Map<String, List<AttendRow>> byEmployee = rows.stream()
                .collect(Collectors.groupingBy(
                        AttendRow::empNo,
                        LinkedHashMap::new,
                        Collectors.toList()));

        // 4. Per-employee computation
        List<AbsenteeismReportResponse> results = new ArrayList<>(byEmployee.size());
        for (List<AttendRow> empRecords : byEmployee.values()) {
            AbsenteeismReportResponse row = computeForEmployee(empRecords, qt, effectiveThreshold);
            if (row != null) results.add(row);
        }

        // Division, then department, then name: the order every view and the PDF read in.
        Comparator<String> text = Comparator.nullsLast(Comparator.comparing((String v) -> v.toLowerCase(Locale.ROOT)));
        results.sort(Comparator
                .comparing(AbsenteeismReportResponse::getDivisionName, text)
                .thenComparing(AbsenteeismReportResponse::getDepartmentName, text)
                .thenComparing(AbsenteeismReportResponse::getEmpName, text));
        log.info("[AbsenteeismReport] computed {} qualifying employees", results.size());
        return results;
    }

    // -----------------------------------------------------------------------
    // Algorithm dispatch
    // -----------------------------------------------------------------------

    private AbsenteeismReportResponse computeForEmployee(
            List<AttendRow> records, String queryType, int threshold) {

        return switch (queryType) {
            case "CONTINUOUS"      -> computeContinuous(records, threshold);
            case "TOTAL_IN_PERIOD" -> computeTotalInPeriod(records, threshold);
            case "LATE_IN"         -> computeLateIn(records);
            case "EARLY_OUT"       -> computeEarlyOut(records);
            case "LATE_OUT"        -> computeLateOut(records);
            case "EARLY_IN"        -> computeEarlyIn(records);
            default -> {
                log.warn("[AbsenteeismReport] unknown queryType='{}', skipping employee", queryType);
                yield null;
            }
        };
    }

    // -----------------------------------------------------------------------
    // CONTINUOUS ABSENCE
    // -----------------------------------------------------------------------

    private AbsenteeismReportResponse computeContinuous(
            List<AttendRow> records, int threshold) {

        int maxStreak     = 0;
        int currentStreak = 0;
        List<String> bestDates    = new ArrayList<>();
        List<String> currentDates = new ArrayList<>();

        for (AttendRow r : records) {
            String status = normalise(r.status());
            if (NEUTRAL_STATUSES.contains(status)) continue;
            if ("ABSENT".equals(status)) {
                currentStreak++;
                currentDates.add(r.attendDate().format(ISO));
                if (currentStreak > maxStreak) {
                    maxStreak  = currentStreak;
                    bestDates  = new ArrayList<>(currentDates);
                }
            } else {
                currentStreak = 0;
                currentDates.clear();
            }
        }

        if (maxStreak < threshold) return null;
        return buildResponse(records.get(0), bestDates, bestDates.size(), maxStreak);
    }

    // -----------------------------------------------------------------------
    // TOTAL ABSENT IN PERIOD
    // -----------------------------------------------------------------------

    private AbsenteeismReportResponse computeTotalInPeriod(
            List<AttendRow> records, int threshold) {

        List<String> absentDates = records.stream()
                .filter(r -> "ABSENT".equals(normalise(r.status())))
                .map(r -> r.attendDate().format(ISO))
                .collect(Collectors.toList());

        if (absentDates.size() < threshold) return null;
        return buildResponse(records.get(0), absentDates, absentDates.size(), null);
    }

    // -----------------------------------------------------------------------
    // LATE IN (uses isLateEntry flag set by attendance processor)
    // -----------------------------------------------------------------------

    private AbsenteeismReportResponse computeLateIn(List<AttendRow> records) {
        List<String> dates = records.stream()
                .filter(r -> Boolean.TRUE.equals(r.isLateEntry()))
                .map(r -> r.attendDate().format(ISO))
                .collect(Collectors.toList());

        if (dates.isEmpty()) return null;
        return buildResponse(records.get(0), dates, dates.size(), null);
    }

    // -----------------------------------------------------------------------
    // EARLY OUT (uses isEarlyExit flag set by attendance processor)
    // -----------------------------------------------------------------------

    private AbsenteeismReportResponse computeEarlyOut(List<AttendRow> records) {
        List<String> dates = records.stream()
                .filter(r -> Boolean.TRUE.equals(r.isEarlyExit()))
                .map(r -> r.attendDate().format(ISO))
                .collect(Collectors.toList());

        if (dates.isEmpty()) return null;
        return buildResponse(records.get(0), dates, dates.size(), null);
    }

    // -----------------------------------------------------------------------
    // LATE OUT (lastOutTime is more than lateOutMins after shift.endTime)
    // -----------------------------------------------------------------------

    private AbsenteeismReportResponse computeLateOut(List<AttendRow> records) {
        List<String> dates = new ArrayList<>();
        for (AttendRow r : records) {
            if (r.lastOutTime() == null || r.shiftEndTime() == null) continue;
            int buffer = r.lateOutMins() != null ? r.lateOutMins() : 0;
            int diff   = diffMins(r.shiftEndTime(), r.lastOutTime());
            if (diff > buffer) dates.add(r.attendDate().format(ISO));
        }
        if (dates.isEmpty()) return null;
        return buildResponse(records.get(0), dates, dates.size(), null);
    }

    // -----------------------------------------------------------------------
    // EARLY IN (firstInTime is more than earlyInMins before shift.startTime)
    // -----------------------------------------------------------------------

    private AbsenteeismReportResponse computeEarlyIn(List<AttendRow> records) {
        List<String> dates = new ArrayList<>();
        for (AttendRow r : records) {
            if (r.firstInTime() == null || r.shiftStartTime() == null) continue;
            int buffer = r.earlyInMins() != null ? r.earlyInMins() : 0;
            int diff   = diffMins(r.shiftStartTime(), r.firstInTime());
            if (diff < -buffer) dates.add(r.attendDate().format(ISO));
        }
        if (dates.isEmpty()) return null;
        return buildResponse(records.get(0), dates, dates.size(), null);
    }

    // -----------------------------------------------------------------------
    // DTO builder (reads from AttendRow instead of entity navigation)
    // -----------------------------------------------------------------------

    private AbsenteeismReportResponse buildResponse(
            AttendRow rep,
            List<String> exceptionDates,
            int totalCount,
            Integer maxConsecutiveDays) {

        return AbsenteeismReportResponse.builder()
                .empNo(rep.empNo())
                .empName(rep.empName())
                .branchName(rep.branchName())
                .categoryName(rep.categoryName())
                .divisionName(rep.divisionName())
                .departmentName(rep.departmentName())
                .designationName(rep.designationName())
                .shiftName(rep.shiftName())
                .totalAbsentDays(totalCount)
                .absentDates(exceptionDates)
                .maxConsecutiveDays(maxConsecutiveDays)
                .build();
    }

    // -----------------------------------------------------------------------
    // Utility
    // -----------------------------------------------------------------------

    /**
     * Lower-cased LIKE pattern for the employee number / name search, or "" when there is no
     * search (an empty string rather than null keeps Postgres from having to infer a parameter type).
     */
    static String toSearchPattern(String searchTerm) {
        if (searchTerm == null || searchTerm.isBlank()) return "";
        String t = searchTerm.trim().toLowerCase(Locale.ROOT);
        return "%" + t + "%";
    }

    private boolean isAbsenceType(String qt) {
        return "CONTINUOUS".equals(qt) || "TOTAL_IN_PERIOD".equals(qt);
    }

    private String normalise(String status) {
        if (status == null) return "ABSENT";
        String up = status.trim().toUpperCase(Locale.ROOT);
        return "WEEKOFF".equals(up) ? "WEEK_OFF" : up;
    }

    /**
     * Calculates the difference in minutes between two LocalTimes, accounting for
     * midnight wrap-arounds. Positive if target is AFTER anchor, negative if BEFORE.
     */
    private int diffMins(LocalTime anchor, LocalTime target) {
        int diff = (target.getHour() * 60 + target.getMinute()) -
                   (anchor.getHour() * 60 + anchor.getMinute());
        if (diff > 720)  diff -= 1440;
        else if (diff < -720) diff += 1440;
        return diff;
    }

    // -----------------------------------------------------------------------
    // PDF Export
    // -----------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public byte[] exportToPdf(
            String queryType, LocalDate startDate, LocalDate endDate, int threshold,
            Integer branchId, Integer divisionId, Integer departmentId, Integer designationId,
            Integer categoryId, Integer shiftId, String searchTerm, String groupType) {

        List<AbsenteeismReportResponse> allData = getReportAll(
                queryType, startDate, endDate, threshold,
                branchId, divisionId, departmentId, designationId, categoryId, shiftId, searchTerm);

        // Group data based on groupType
        Map<String, List<AbsenteeismReportResponse>> groupedData = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (AbsenteeismReportResponse curr : allData) {
            String groupKey = "All Employees";
            if ("division_dept".equals(groupType)) {
                String div  = curr.getDivisionName()  != null ? curr.getDivisionName()  : "Unknown Division";
                String dept = curr.getDepartmentName() != null ? curr.getDepartmentName() : "Unknown Department";
                groupKey = div + " - " + dept;
            } else if ("shift".equals(groupType)) {
                groupKey = curr.getShiftName()    != null ? curr.getShiftName()    : "Unknown Shift";
            } else if ("category".equals(groupType)) {
                groupKey = curr.getCategoryName() != null ? curr.getCategoryName() : "Unknown Category";
            }
            groupedData.computeIfAbsent(groupKey, k -> new ArrayList<>()).add(curr);
        }

        // Compute list of days in the month (e.g. 1 to 31)
        List<Integer> monthDays = new java.util.ArrayList<>();
        for (int i = 1; i <= endDate.getDayOfMonth(); i++) monthDays.add(i);

        // Map employee number to their set of exception days
        Map<String, java.util.Set<Integer>> exceptionDaysMap = new java.util.HashMap<>();
        for (AbsenteeismReportResponse curr : allData) {
            java.util.Set<Integer> days = new java.util.HashSet<>();
            if (curr.getAbsentDates() != null) {
                for (String dateStr : curr.getAbsentDates()) {
                    days.add(java.time.LocalDate.parse(dateStr).getDayOfMonth());
                }
            }
            exceptionDaysMap.put(curr.getEmpNo(), days);
        }

        Context context = new Context();
        context.setVariable("groupedData",      groupedData);
        context.setVariable("monthDays",        monthDays);
        context.setVariable("exceptionDaysMap", exceptionDaysMap);
        // Division and department are already in the group heading when grouped by them.
        context.setVariable("showOrgColumns", !"division_dept".equals(groupType));
        context.setVariable("showGroupHeader",
                "division_dept".equals(groupType) || "shift".equals(groupType) || "category".equals(groupType));
        context.setVariable("reportTitle",      getReportTitle(queryType));
        context.setVariable("period",
                startDate.format(DateTimeFormatter.ofPattern("MMM dd, yyyy")) +
                " - " +
                endDate.format(DateTimeFormatter.ofPattern("MMM dd, yyyy")));
        context.setVariable("isAbsentQuery",
                "CONTINUOUS".equals(queryType) || "TOTAL_IN_PERIOD".equals(queryType));

        String html = templateEngine.process("reports/absenteeism-report", context);
        return gotenbergReportRenderer.renderToPdf(html, Collections.emptyList());
    }

    private String getReportTitle(String queryType) {
        return switch (queryType) {
            case "CONTINUOUS"      -> "Continuous Absence Report";
            case "TOTAL_IN_PERIOD" -> "Total Absent in Period Report";
            case "LATE_IN"         -> "Late In Report";
            case "EARLY_OUT"       -> "Early Out Report";
            case "LATE_OUT"        -> "Late Out Report";
            case "EARLY_IN"        -> "Early In Report";
            default                -> "Absenteeism Report";
        };
    }
}
