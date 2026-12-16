package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.WorkValidationGroupBy;
import com.jeevantech.payroll.dto.response.employee.WorkValidationGroupedResponse;
import com.jeevantech.payroll.dto.response.employee.WorkValidationGroupedResponse.Group;
import com.jeevantech.payroll.dto.response.employee.WorkValidationGroupedResponse.Stats;
import com.jeevantech.payroll.dto.response.employee.WorkValidationResponse;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Arranges validation rows as Division > Department > Shift > employees - or by salary category or
 * shift alone - totalled at every level.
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

    /** One level of the tree: its name, the short prefix used in group keys, and how a row is labelled. */
    private record Level(String name, String keyPrefix, Function<WorkValidationResponse, String> label) {}

    private static final Level DIVISION = new Level("DIVISION", "D", r -> label(r.getDivision()));
    private static final Level DEPARTMENT = new Level("DEPARTMENT", "P", r -> label(r.getDepartment()));
    private static final Level SHIFT = new Level("SHIFT", "S", r -> label(r.getShiftName()));
    private static final Level CATEGORY = new Level("CATEGORY", "C", r -> label(r.getCategoryName()));

    private static List<Level> levels(WorkValidationGroupBy groupBy) {
        return switch (groupBy == null ? WorkValidationGroupBy.OVERALL : groupBy) {
            case OVERALL -> List.of(DIVISION, DEPARTMENT, SHIFT);
            case CATEGORY -> List.of(CATEGORY);
            case SHIFT -> List.of(SHIFT);
        };
    }

    static WorkValidationGroupedResponse group(List<WorkValidationResponse> input, WorkValidationGroupBy groupBy) {
        List<WorkValidationResponse> rows = new ArrayList<>(input);
        rows.sort(withinGroup());
        return WorkValidationGroupedResponse.builder()
                .summary(stats(rows))
                .groups(buildLevel(rows, levels(groupBy), 0, ""))
                .build();
    }

    /** The rows as a flat list in the order the groups show them, for the table and the spreadsheet. */
    static List<WorkValidationResponse> ordered(List<WorkValidationResponse> input, WorkValidationGroupBy groupBy) {
        Comparator<WorkValidationResponse> order = null;
        for (Level level : levels(groupBy)) {
            Comparator<WorkValidationResponse> byLevel = Comparator.comparing(level.label(), LABEL_ORDER);
            order = order == null ? byLevel : order.thenComparing(byLevel);
        }
        List<WorkValidationResponse> rows = new ArrayList<>(input);
        rows.sort(order.thenComparing(withinGroup()));
        return rows;
    }

    /** Within a group: earliest day first, then employee number (9 before 10). */
    private static Comparator<WorkValidationResponse> withinGroup() {
        return Comparator
                .comparing(WorkValidationResponse::getAttendDate, Comparator.nullsLast(Comparator.<String>naturalOrder()))
                .thenComparing(WorkValidationResponse::getEmpNo, WorkValidationGrouping::empNoOrder);
    }

    /** The groups at {@code depth}, alphabetical with Unassigned last; only the last level holds rows. */
    private static List<Group> buildLevel(List<WorkValidationResponse> rows, List<Level> levels, int depth,
                                          String parentKey) {
        Level level = levels.get(depth);
        boolean innermost = depth == levels.size() - 1;
        List<Group> groups = new ArrayList<>();
        byLabel(rows, level.label()).forEach((label, groupRows) -> {
            String key = parentKey + (depth == 0 ? "" : "/") + level.keyPrefix() + ":" + label;
            Group.GroupBuilder node = Group.builder()
                    .key(key).level(level.name()).label(label).stats(stats(groupRows));
            if (innermost) node.rows(groupRows);
            else node.children(buildLevel(groupRows, levels, depth + 1, key));
            groups.add(node.build());
        });
        return groups;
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
