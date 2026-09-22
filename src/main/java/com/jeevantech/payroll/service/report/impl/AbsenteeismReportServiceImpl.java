package com.jeevantech.payroll.service.report.impl;

import com.jeevantech.payroll.dto.response.report.AbsenteeismReportResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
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
 * Strategy:
 * 1. Fetch all EmpAttendDailySummary rows in the date range via the dedicated
 *    repository query (eager-fetches employee + jobDetail + salaryCategory + shift).
 * 2. Apply optional dimension filters in-memory.
 * 3. Group records by empNo and run the query-type algorithm per employee.
 * 4. Threshold is honoured for CONTINUOUS / TOTAL_IN_PERIOD;
 *    for all late/early types the threshold is effectively 1.
 * 5. The full computed list is paginated in-memory before being returned.
 *    NOTE: In-memory pagination is correct here because the business logic
 *    (streak computation) must run across ALL attendance rows for an employee
 *    before we can decide whether that employee qualifies -- it cannot be
 *    split at the DB level.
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
    private final GotenbergReportRenderer gotenbergReportRenderer;
    private final SpringTemplateEngine templateEngine;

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
            Pageable pageable) {

        List<AbsenteeismReportResponse> all = computeAll(
                queryType, startDate, endDate, threshold,
                branchId, divisionId, departmentId, designationId, categoryId, shiftId);

        int total = all.size();
        int fromIndex = (int) pageable.getOffset();
        int toIndex = Math.min(fromIndex + pageable.getPageSize(), total);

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
            Integer shiftId) {

        return computeAll(queryType, startDate, endDate, threshold,
                branchId, divisionId, departmentId, designationId, categoryId, shiftId);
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
            Integer shiftId) {

        // 1. Normalise inputs
        if (startDate == null) startDate = LocalDate.now();
        if (endDate == null) endDate = startDate;
        if (startDate.isAfter(endDate)) {
            LocalDate tmp = startDate;
            startDate = endDate;
            endDate = tmp;
        }

        final String qt = (queryType == null ? "CONTINUOUS" : queryType.trim().toUpperCase(Locale.ROOT));
        final int effectiveThreshold = isAbsenceType(qt) ? Math.max(1, threshold) : 1;

        log.info("[AbsenteeismReport] type={} range=[{},{}] threshold={} filters: branch={} div={} dept={} desg={} cat={} shift={}",
                qt, startDate, endDate, effectiveThreshold,
                branchId, divisionId, departmentId, designationId, categoryId, shiftId);

        // 2. Fetch from DB (filters pushed to DB to avoid loading the entire table)
        List<EmpAttendDailySummary> summaries = summaryRepo.findAllByDateRangeForReport(
                startDate, endDate, branchId, divisionId, departmentId, designationId, categoryId, shiftId);

        // 3. Group by employee (LinkedHashMap preserves empNo order from query)
        Map<String, List<EmpAttendDailySummary>> byEmployee = summaries.stream()
                .collect(Collectors.groupingBy(
                        s -> s.getEmployee().getEmpNo(),
                        LinkedHashMap::new,
                        Collectors.toList()));

        // 4. Per-employee computation
        List<AbsenteeismReportResponse> results = new ArrayList<>(byEmployee.size());
        for (List<EmpAttendDailySummary> empRecords : byEmployee.values()) {
            empRecords.sort(Comparator.comparing(EmpAttendDailySummary::getAttendDate));
            AbsenteeismReportResponse row = computeForEmployee(empRecords, qt, effectiveThreshold);
            if (row != null) results.add(row);
        }

        results.sort(Comparator.comparing(r -> r.getEmpName().toLowerCase(Locale.ROOT)));
        log.info("[AbsenteeismReport] computed {} employees", results.size());
        return results;
    }

    // -----------------------------------------------------------------------
    // Algorithm dispatch
    // -----------------------------------------------------------------------

    private AbsenteeismReportResponse computeForEmployee(
            List<EmpAttendDailySummary> records, String queryType, int threshold) {

        return switch (queryType) {
            case "CONTINUOUS" -> computeContinuous(records, threshold);
            case "TOTAL_IN_PERIOD" -> computeTotalInPeriod(records, threshold);
            case "LATE_IN" -> computeLateIn(records);
            case "EARLY_OUT" -> computeEarlyOut(records);
            case "LATE_OUT" -> computeLateOut(records);
            case "EARLY_IN" -> computeEarlyIn(records);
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
            List<EmpAttendDailySummary> records, int threshold) {

        int maxStreak = 0;
        int currentStreak = 0;
        List<String> bestDates = new ArrayList<>();
        List<String> currentDates = new ArrayList<>();

        for (EmpAttendDailySummary r : records) {
            String status = normalise(r.getStatus());
            if (NEUTRAL_STATUSES.contains(status)) {
                continue; // transparent - does not break or increment streak
            }
            if ("ABSENT".equals(status)) {
                currentStreak++;
                currentDates.add(r.getAttendDate().format(ISO));
                if (currentStreak > maxStreak) {
                    maxStreak = currentStreak;
                    bestDates = new ArrayList<>(currentDates);
                }
            } else {
                // PRESENT, HALF_DAY, LEAVE etc. break the streak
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
            List<EmpAttendDailySummary> records, int threshold) {

        List<String> absentDates = records.stream()
                .filter(r -> "ABSENT".equals(normalise(r.getStatus())))
                .map(r -> r.getAttendDate().format(ISO))
                .collect(Collectors.toList());

        if (absentDates.size() < threshold) return null;
        return buildResponse(records.get(0), absentDates, absentDates.size(), null);
    }

    // -----------------------------------------------------------------------
    // LATE IN (uses isLateEntry flag set by attendance processor)
    // -----------------------------------------------------------------------

    private AbsenteeismReportResponse computeLateIn(List<EmpAttendDailySummary> records) {
        List<String> dates = records.stream()
                .filter(r -> Boolean.TRUE.equals(r.getIsLateEntry()))
                .map(r -> r.getAttendDate().format(ISO))
                .collect(Collectors.toList());

        if (dates.isEmpty()) return null;
        return buildResponse(records.get(0), dates, dates.size(), null);
    }

    // -----------------------------------------------------------------------
    // EARLY OUT (uses isEarlyExit flag set by attendance processor)
    // -----------------------------------------------------------------------

    private AbsenteeismReportResponse computeEarlyOut(List<EmpAttendDailySummary> records) {
        List<String> dates = records.stream()
                .filter(r -> Boolean.TRUE.equals(r.getIsEarlyExit()))
                .map(r -> r.getAttendDate().format(ISO))
                .collect(Collectors.toList());

        if (dates.isEmpty()) return null;
        return buildResponse(records.get(0), dates, dates.size(), null);
    }

    // -----------------------------------------------------------------------
    // LATE OUT (lastOutTime is more than lateOutMins after shift.endTime)
    // -----------------------------------------------------------------------

    private AbsenteeismReportResponse computeLateOut(List<EmpAttendDailySummary> records) {
        List<String> dates = new ArrayList<>();
        for (EmpAttendDailySummary r : records) {
            if (r.getLastOutTime() == null) continue;
            MasterShift shift = r.getShift();
            if (shift == null || shift.getEndTime() == null) continue;

            int buffer = shift.getLateOutMins() != null ? shift.getLateOutMins() : 0;
            int diff = diffMins(shift.getEndTime(), r.getLastOutTime());
            if (diff > buffer) {
                dates.add(r.getAttendDate().format(ISO));
            }
        }
        if (dates.isEmpty()) return null;
        return buildResponse(records.get(0), dates, dates.size(), null);
    }

    // -----------------------------------------------------------------------
    // EARLY IN (firstInTime is more than earlyInMins before shift.startTime)
    // -----------------------------------------------------------------------

    private AbsenteeismReportResponse computeEarlyIn(List<EmpAttendDailySummary> records) {
        List<String> dates = new ArrayList<>();
        for (EmpAttendDailySummary r : records) {
            if (r.getFirstInTime() == null) continue;
            MasterShift shift = r.getShift();
            if (shift == null || shift.getStartTime() == null) continue;

            int buffer = shift.getEarlyInMins() != null ? shift.getEarlyInMins() : 0;
            int diff = diffMins(shift.getStartTime(), r.getFirstInTime());
            if (diff < -buffer) {
                dates.add(r.getAttendDate().format(ISO));
            }
        }
        if (dates.isEmpty()) return null;
        return buildResponse(records.get(0), dates, dates.size(), null);
    }

    // -----------------------------------------------------------------------
    // DTO builder
    // -----------------------------------------------------------------------

    private AbsenteeismReportResponse buildResponse(
            EmpAttendDailySummary rep,
            List<String> exceptionDates,
            int totalCount,
            Integer maxConsecutiveDays) {

        var emp = rep.getEmployee();
        EmpJobDetail jd = (emp != null) ? emp.getJobDetail() : null;
        String shiftName = (rep.getShift() != null) ? rep.getShift().getShiftName() : null;

        return AbsenteeismReportResponse.builder()
                .empNo(emp != null ? emp.getEmpNo() : "")
                .empName(emp != null ? emp.getEmpName() : "")
                .branchName(rep.getBranch() != null ? rep.getBranch().getBranchName() : null)
                .categoryName(jd != null && jd.getSalaryCategory() != null ? jd.getSalaryCategory().getCategoryName() : null)
                .divisionName(jd != null && jd.getDivision() != null ? jd.getDivision().getLookupValue() : null)
                .departmentName(jd != null && jd.getDepartment() != null ? jd.getDepartment().getLookupValue() : null)
                .designationName(jd != null && jd.getDesignation() != null ? jd.getDesignation().getLookupValue() : null)
                .shiftName(shiftName)
                .totalAbsentDays(totalCount)
                .absentDates(exceptionDates)
                .maxConsecutiveDays(maxConsecutiveDays)
                .build();
    }

    // -----------------------------------------------------------------------
    // Utility
    // -----------------------------------------------------------------------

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
        if (diff > 720) {
            diff -= 1440; // target is actually before anchor (wrapped around midnight)
        } else if (diff < -720) {
            diff += 1440; // target is actually after anchor (wrapped around midnight)
        }
        return diff;
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportToPdf(
            String queryType, LocalDate startDate, LocalDate endDate, int threshold,
            Integer branchId, Integer divisionId, Integer departmentId, Integer designationId,
            Integer categoryId, Integer shiftId, String groupType) {
        
        List<AbsenteeismReportResponse> allData = getReportAll(
                queryType, startDate, endDate, threshold,
                branchId, divisionId, departmentId, designationId, categoryId, shiftId);
                
        // Group data based on groupType
        Map<String, List<AbsenteeismReportResponse>> groupedData = new LinkedHashMap<>();
        
        for (AbsenteeismReportResponse curr : allData) {
            String groupKey = "All Employees";
            if ("division_dept".equals(groupType)) {
                String div = curr.getDivisionName() != null ? curr.getDivisionName() : "Unknown Division";
                String dept = curr.getDepartmentName() != null ? curr.getDepartmentName() : "Unknown Department";
                groupKey = div + " - " + dept;
            } else if ("shift".equals(groupType)) {
                groupKey = curr.getShiftName() != null ? curr.getShiftName() : "Unknown Shift";
            } else if ("category".equals(groupType)) {
                groupKey = curr.getCategoryName() != null ? curr.getCategoryName() : "Unknown Category";
            }
            groupedData.computeIfAbsent(groupKey, k -> new ArrayList<>()).add(curr);
        }
        
        // Compute list of days in the month (e.g. 1 to 31)
        List<Integer> monthDays = new java.util.ArrayList<>();
        for (int i = 1; i <= endDate.getDayOfMonth(); i++) {
            monthDays.add(i);
        }
        
        // Map employee number to their set of exception days
        Map<String, java.util.Set<Integer>> exceptionDaysMap = new java.util.HashMap<>();
        for (AbsenteeismReportResponse curr : allData) {
            java.util.Set<Integer> days = new java.util.HashSet<>();
            if (curr.getAbsentDates() != null) {
                for (String dateStr : curr.getAbsentDates()) {
                    java.time.LocalDate d = java.time.LocalDate.parse(dateStr);
                    days.add(d.getDayOfMonth());
                }
            }
            exceptionDaysMap.put(curr.getEmpNo(), days);
        }

        // Prepare context
        Context context = new Context();
        context.setVariable("groupedData", groupedData);
        context.setVariable("monthDays", monthDays);
        context.setVariable("exceptionDaysMap", exceptionDaysMap);
        context.setVariable("reportTitle", getReportTitle(queryType));
        context.setVariable("period", startDate.format(DateTimeFormatter.ofPattern("MMM dd, yyyy")) + " - " + endDate.format(DateTimeFormatter.ofPattern("MMM dd, yyyy")));
        context.setVariable("isAbsentQuery", "CONTINUOUS".equals(queryType) || "TOTAL_IN_PERIOD".equals(queryType));
        
        String html = templateEngine.process("reports/absenteeism-report", context);
        return gotenbergReportRenderer.renderToPdf(html, Collections.emptyList());
    }
    
    private String getReportTitle(String queryType) {
        switch (queryType) {
            case "CONTINUOUS": return "Continuous Absence Report";
            case "TOTAL_IN_PERIOD": return "Total Absent in Period Report";
            case "LATE_IN": return "Late In Report";
            case "EARLY_OUT": return "Early Out Report";
            case "LATE_OUT": return "Late Out Report";
            case "EARLY_IN": return "Early In Report";
            default: return "Absenteeism Report";
        }
    }
}

