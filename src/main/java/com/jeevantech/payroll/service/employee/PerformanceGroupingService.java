package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.PerformanceFilterRequest;
import com.jeevantech.payroll.dto.response.employee.MachineAssignmentResponse;
import com.jeevantech.payroll.dto.response.employee.PerformanceEmployeeRow;
import com.jeevantech.payroll.dto.response.employee.PerformanceGroup;
import com.jeevantech.payroll.dto.response.employee.PerformanceGroupedResponse;
import com.jeevantech.payroll.dto.response.employee.PerformanceStats;
import com.jeevantech.payroll.dto.response.employee.TaskPerformanceRow;
import com.jeevantech.payroll.repository.master.MasterWorkGradeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The Performance Reports as a tree - Division > Department > Shift > employees - with totals at every
 * level. Filtering and grouping both happen here so the screen only has to draw what it is given.
 *
 * <p>Division and department are the ones shown on each row: for machine work that is where the
 * assigned machines sit, for task work the person's own job record.
 */
@Service
@RequiredArgsConstructor
public class PerformanceGroupingService {

    private static final String UNASSIGNED = "Unassigned";
    private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:\\.\\d+)?");
    /** Alphabetical, ignoring case, with "Unassigned" always last. */
    private static final Comparator<String> LABEL_ORDER = (a, b) -> {
        boolean ua = UNASSIGNED.equals(a);
        boolean ub = UNASSIGNED.equals(b);
        if (ua != ub) return ua ? 1 : -1;
        return String.CASE_INSENSITIVE_ORDER.compare(a, b);
    };

    private final PerformanceDashboardService dashboardService;
    private final MasterWorkGradeRepository workGradeRepository;

    // ── machine work ────────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public PerformanceGroupedResponse<PerformanceEmployeeRow> machineWork(PerformanceFilterRequest f) {
        validate(f);
        Set<String> gradeNames = gradeNames(f.getGradeIds());
        List<PerformanceEmployeeRow> rows = dashboardService
                .getDashboardDataByRange(f.getStartDate(), f.getEndDate(), null, null, null, null)
                .stream()
                .filter(r -> passes(f.getBranchIds(), r.getBranchId()))
                .filter(r -> matchesAny(f.getDivisions(), r.getMachineDivision()))
                .filter(r -> matchesAny(f.getDepartments(), r.getMachineDepartment()))
                .filter(r -> matchesAny(f.getDesignations(), r.getDesignationName()))
                .filter(r -> passes(f.getCategoryIds(), r.getCategoryId()))
                .filter(r -> passes(f.getShiftIds(), r.getShiftId()))
                .filter(r -> matchesAny(f.getMachines(), r.getMachineNo()))
                .filter(r -> isEmpty(f.getGradeIds())
                        || (r.getWorkGradeId() != null && f.getGradeIds().contains(r.getWorkGradeId()))
                        || (r.getGrade() != null && gradeNames.contains(r.getGrade().trim().toLowerCase())))
                .filter(r -> isEmpty(f.getWorkLoads()) || containsIgnoreCase(f.getWorkLoads(), r.getMachineCompareStatus()))
                .filter(r -> inEfficiencyRange(f, number(r.getEfficiencyText())))
                .filter(r -> matchesSearch(f.getSearch(), r.getEmpNo(), r.getEmpName(), r.getMachineNo()))
                .sorted(Comparator.comparing(MachineAssignmentResponse::getEmpNo, PerformanceGroupingService::empNoOrder))
                .map(PerformanceEmployeeRow::from)
                .collect(Collectors.toList());

        return group(rows,
                r -> label(r.getMachineDivision()),
                r -> label(r.getMachineDepartment()),
                r -> label(r.getShiftName()),
                PerformanceEmployeeRow::getPerformance,
                PerformanceEmployeeRow::getMachineCompareStatus,
                r -> number(r.getEfficiencyText()),
                null);
    }

    // ── task work ───────────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public PerformanceGroupedResponse<TaskPerformanceRow> taskWork(PerformanceFilterRequest f) {
        validate(f);
        List<TaskPerformanceRow> rows = dashboardService
                .getTaskDataByRange(f.getStartDate(), f.getEndDate(), null, null, null)
                .stream()
                .filter(r -> passes(f.getBranchIds(), r.getBranchId()))
                .filter(r -> matchesAny(f.getDivisions(), r.getDivisionName()))
                .filter(r -> matchesAny(f.getDepartments(), r.getDepartmentName()))
                .filter(r -> matchesAny(f.getDesignations(), r.getDesignationName()))
                .filter(r -> passes(f.getCategoryIds(), r.getCategoryId()))
                .filter(r -> passes(f.getShiftIds(), r.getShiftId()))
                // For task work the Work Load filter reads the team headcount: Low, Equal or High.
                .filter(r -> isEmpty(f.getWorkLoads()) || containsIgnoreCase(f.getWorkLoads(), r.getHeadcountStatus()))
                .filter(r -> inEfficiencyRange(f, r.getEfficiencyPercent() != null ? r.getEfficiencyPercent().doubleValue() : null))
                .filter(r -> matchesSearch(f.getSearch(), r.getEmpNo(), r.getEmpName(), r.getTaskNames()))
                .sorted(Comparator.comparing(TaskPerformanceRow::getDate, Comparator.reverseOrder())
                        .thenComparing(TaskPerformanceRow::getEmpNo, PerformanceGroupingService::empNoOrder))
                .collect(Collectors.toList());

        return group(rows,
                r -> label(r.getDivisionName()),
                r -> label(r.getDepartmentName()),
                r -> label(r.getShiftName()),
                TaskPerformanceRow::getPerformance,
                TaskPerformanceRow::getHeadcountStatus,
                r -> r.getEfficiencyPercent() != null ? r.getEfficiencyPercent().doubleValue() : null,
                // Headcount belongs to the team, so a team counts once however many of its people are listed.
                r -> r.getDate() + "|" + r.getTaskNames() + "|" + r.getTeamSize() + "|" + r.getTeamRating());
    }

    // ── grouping ────────────────────────────────────────────────────────────────────────────────

    private <T> PerformanceGroupedResponse<T> group(
            List<T> rows,
            Function<T, String> division, Function<T, String> department, Function<T, String> shift,
            Function<T, String> performance, Function<T, String> capacity,
            Function<T, Double> efficiency, Function<T, String> teamKey) {

        List<PerformanceGroup<T>> divisions = new ArrayList<>();
        Map<String, List<T>> byDivision = rows.stream()
                .collect(Collectors.groupingBy(division, () -> new TreeMap<>(LABEL_ORDER), Collectors.toList()));
        byDivision.forEach((divLabel, divRows) -> {
            String divKey = "D:" + divLabel;
            List<PerformanceGroup<T>> departments = new ArrayList<>();
            Map<String, List<T>> byDepartment = divRows.stream()
                    .collect(Collectors.groupingBy(department, () -> new TreeMap<>(LABEL_ORDER), Collectors.toList()));
            byDepartment.forEach((deptLabel, deptRows) -> {
                String deptKey = divKey + "/P:" + deptLabel;
                List<PerformanceGroup<T>> shifts = new ArrayList<>();
                Map<String, List<T>> byShift = deptRows.stream()
                        .collect(Collectors.groupingBy(shift, () -> new TreeMap<>(LABEL_ORDER), Collectors.toList()));
                byShift.forEach((shiftLabel, shiftRows) -> shifts.add(PerformanceGroup.<T>builder()
                        .key(deptKey + "/S:" + shiftLabel)
                        .level("SHIFT")
                        .label(shiftLabel)
                        .stats(stats(shiftRows, performance, capacity, efficiency, teamKey))
                        .rows(shiftRows)
                        .build()));
                departments.add(PerformanceGroup.<T>builder()
                        .key(deptKey).level("DEPARTMENT").label(deptLabel)
                        .stats(stats(deptRows, performance, capacity, efficiency, teamKey))
                        .children(shifts)
                        .build());
            });
            divisions.add(PerformanceGroup.<T>builder()
                    .key(divKey).level("DIVISION").label(divLabel)
                    .stats(stats(divRows, performance, capacity, efficiency, teamKey))
                    .children(departments)
                    .build());
        });

        return PerformanceGroupedResponse.<T>builder()
                .summary(stats(rows, performance, capacity, efficiency, teamKey))
                .groups(divisions)
                .build();
    }

    private <T> PerformanceStats stats(
            List<T> rows, Function<T, String> performance, Function<T, String> capacity,
            Function<T, Double> efficiency, Function<T, String> teamKey) {
        int better = 0, good = 0, bad = 0;
        double sum = 0;
        int rated = 0;
        for (T r : rows) {
            String p = performance.apply(r);
            if ("Better".equalsIgnoreCase(p)) better++;
            else if ("Good".equalsIgnoreCase(p)) good++;
            else if ("Bad".equalsIgnoreCase(p)) bad++;
            Double e = efficiency.apply(r);
            if (e != null) { sum += e; rated++; }
        }
        Collection<T> capacityRows = rows;
        if (teamKey != null) {
            Map<String, T> teams = new LinkedHashMap<>();
            rows.forEach(r -> teams.putIfAbsent(teamKey.apply(r), r));
            capacityRows = teams.values();
        }
        int high = 0, equal = 0, low = 0;
        for (T r : capacityRows) {
            String c = capacity.apply(r);
            if ("High".equalsIgnoreCase(c)) high++;
            else if ("Equal".equalsIgnoreCase(c)) equal++;
            else if ("Low".equalsIgnoreCase(c)) low++;
        }
        return PerformanceStats.builder()
                .total(rows.size()).better(better).good(good).bad(bad)
                .highCapacity(high).equalCapacity(equal).lowCapacity(low)
                .avgEfficiency(rated > 0 ? Math.round(sum / rated * 10.0) / 10.0 : null)
                .build();
    }

    // ── helpers ─────────────────────────────────────────────────────────────────────────────────

    private void validate(PerformanceFilterRequest f) {
        if (f.getEndDate().isBefore(f.getStartDate())) {
            throw new IllegalArgumentException("End date cannot be before the start date");
        }
        if (f.getEffMin() != null && f.getEffMax() != null && f.getEffMin() > f.getEffMax()) {
            throw new IllegalArgumentException("Minimum efficiency cannot be above the maximum");
        }
    }

    private Set<String> gradeNames(List<Integer> gradeIds) {
        if (isEmpty(gradeIds)) return Set.of();
        return workGradeRepository.findAllById(gradeIds).stream()
                .map(g -> g.getGrade())
                .filter(Objects::nonNull)
                .map(g -> g.trim().toLowerCase())
                .collect(Collectors.toSet());
    }

    private static String label(String v) {
        return v == null || v.isBlank() || "-".equals(v.trim()) ? UNASSIGNED : v.trim();
    }

    private static boolean isEmpty(Collection<?> c) {
        return c == null || c.isEmpty();
    }

    private static <V> boolean passes(List<V> wanted, V actual) {
        return isEmpty(wanted) || (actual != null && wanted.contains(actual));
    }

    private static boolean containsIgnoreCase(List<String> wanted, String actual) {
        return actual != null && wanted.stream().anyMatch(w -> w != null && w.trim().equalsIgnoreCase(actual.trim()));
    }

    /** A machine can sit in several departments, stored as "A, B"; any one of them may match. */
    private static boolean matchesAny(List<String> wanted, String joined) {
        if (isEmpty(wanted)) return true;
        if (joined == null) return false;
        for (String part : joined.split(",")) {
            if (containsIgnoreCase(wanted, part)) return true;
        }
        return false;
    }

    private static boolean matchesSearch(String search, String... fields) {
        if (search == null || search.isBlank()) return true;
        String q = search.trim().toLowerCase();
        for (String field : fields) {
            if (field != null && field.toLowerCase().contains(q)) return true;
        }
        return false;
    }

    /** Efficiency is typed as free text ("90", "88.00", "92%"); a row with no number cannot match a range. */
    private static Double number(String text) {
        if (text == null) return null;
        Matcher m = NUMBER.matcher(text);
        return m.find() ? Double.valueOf(m.group()) : null;
    }

    private static boolean inEfficiencyRange(PerformanceFilterRequest f, Double efficiency) {
        if (f.getEffMin() == null && f.getEffMax() == null) return true;
        if (efficiency == null) return false;
        return (f.getEffMin() == null || efficiency >= f.getEffMin())
                && (f.getEffMax() == null || efficiency <= f.getEffMax());
    }

    /** 9 before 10, not after. */
    private static int empNoOrder(String a, String b) {
        String x = a == null ? "" : a;
        String y = b == null ? "" : b;
        try {
            return Long.compare(Long.parseLong(x), Long.parseLong(y));
        } catch (NumberFormatException e) {
            return x.compareToIgnoreCase(y);
        }
    }
}
