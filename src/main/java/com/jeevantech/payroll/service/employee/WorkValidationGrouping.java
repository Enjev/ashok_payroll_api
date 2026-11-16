package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.response.employee.WorkValidationGroupedResponse;
import com.jeevantech.payroll.dto.response.employee.WorkValidationGroupedResponse.Group;
import com.jeevantech.payroll.dto.response.employee.WorkValidationGroupedResponse.Stats;
import com.jeevantech.payroll.dto.response.employee.WorkValidationResponse;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Arranges validation rows as Division > Department > Shift > employees, totalled at every level.
 * Pure: it only arranges rows it is given, so the filtering stays with the report itself.
 */
final class WorkValidationGrouping {

    private static final String UNASSIGNED = "Unassigned";
    /** Alphabetical, ignoring case, with "Unassigned" always last. */
    private static final Comparator<String> LABEL_ORDER = (a, b) -> {
        boolean ua = UNASSIGNED.equals(a);
        boolean ub = UNASSIGNED.equals(b);
        if (ua != ub) return ua ? 1 : -1;
        return String.CASE_INSENSITIVE_ORDER.compare(a, b);
    };

    private WorkValidationGrouping() {}

    static WorkValidationGroupedResponse group(List<WorkValidationResponse> input) {
        // Within a shift: earliest day first, then employee number (9 before 10).
        List<WorkValidationResponse> rows = new ArrayList<>(input);
        rows.sort(Comparator
                .comparing(WorkValidationResponse::getAttendDate, Comparator.nullsLast(Comparator.<String>naturalOrder()))
                .thenComparing(WorkValidationResponse::getEmpNo, WorkValidationGrouping::empNoOrder));

        List<Group> divisions = new ArrayList<>();
        byLabel(rows, r -> label(r.getDivision())).forEach((divLabel, divRows) -> {
            String divKey = "D:" + divLabel;
            List<Group> departments = new ArrayList<>();
            byLabel(divRows, r -> label(r.getDepartment())).forEach((deptLabel, deptRows) -> {
                String deptKey = divKey + "/P:" + deptLabel;
                List<Group> shifts = new ArrayList<>();
                byLabel(deptRows, r -> label(r.getShiftName())).forEach((shiftLabel, shiftRows) ->
                        shifts.add(Group.builder()
                                .key(deptKey + "/S:" + shiftLabel).level("SHIFT").label(shiftLabel)
                                .stats(stats(shiftRows)).rows(shiftRows).build()));
                departments.add(Group.builder()
                        .key(deptKey).level("DEPARTMENT").label(deptLabel)
                        .stats(stats(deptRows)).children(shifts).build());
            });
            divisions.add(Group.builder()
                    .key(divKey).level("DIVISION").label(divLabel)
                    .stats(stats(divRows)).children(departments).build());
        });
        return WorkValidationGroupedResponse.builder().summary(stats(rows)).groups(divisions).build();
    }

    private static Map<String, List<WorkValidationResponse>> byLabel(
            List<WorkValidationResponse> rows, Function<WorkValidationResponse, String> label) {
        return rows.stream().collect(Collectors.groupingBy(label, () -> new TreeMap<>(LABEL_ORDER), Collectors.toList()));
    }

    private static Stats stats(List<WorkValidationResponse> rows) {
        int worked = 0, presentNoAssignment = 0, assignedAbsent = 0, absent = 0, better = 0, good = 0, bad = 0;
        for (WorkValidationResponse r : rows) {
            String s = r.getAssignmentStatus();
            if ("Worked".equals(s)) worked++;
            else if ("Present - No Assignment".equals(s)) presentNoAssignment++;
            else if ("Assigned - Absent".equals(s)) assignedAbsent++;
            else if ("Absent".equals(s)) absent++;
            String p = r.getPerformance();
            if ("Better".equalsIgnoreCase(p)) better++;
            else if ("Good".equalsIgnoreCase(p)) good++;
            else if ("Bad".equalsIgnoreCase(p)) bad++;
        }
        return Stats.builder().total(rows.size()).worked(worked).presentNoAssignment(presentNoAssignment)
                .assignedAbsent(assignedAbsent).absent(absent).better(better).good(good).bad(bad).build();
    }

    private static String label(String v) {
        return v == null || v.isBlank() || "-".equals(v.trim()) ? UNASSIGNED : v.trim();
    }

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
