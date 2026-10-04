package com.jeevantech.payroll.service.attendance;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/**
 * Ranks employees by how often they land in Attendance Correction for their own irregularities.
 *
 * <p>Only flags that point at the employee's punching behaviour count. Overtime, holiday / week-off
 * punches and split sessions are excluded: they are work the employee did, not a pattern to reduce.
 *
 * <p>Score is the sum of a weight per occurrence — a missing or unmatched punch costs the
 * payroll team more than a few minutes late. The irregular-days share (distinct affected days over
 * the days the employee was expected to work) is shown beside it and breaks ties, so a person with
 * the same score over fewer working days ranks as the heavier case.
 */
public final class IrregularityScoring {

    /** Flag type → points per occurrence. Keep this the single place the weights live. */
    public static final Map<String, Integer> WEIGHTS = Map.of(
            "MISSED_IN", 3,
            "MISSED_OUT", 3,
            "ANOMALY", 3,
            "UNMATCHED_PUNCH", 3,
            "INSUFFICIENT_HOURS", 2,
            "LATE_IN", 1,
            "EARLY_OUT", 1);

    private IrregularityScoring() {}

    /** One correction row, reduced to what ranking needs. */
    public record Occurrence(String empNo, String empName, String department, String flagType,
                             LocalDate date, boolean open) {}

    public record Ranked(int rank, String empNo, String empName, String department, int score,
                         int irregularDays, int workingDays, BigDecimal irregularPercent,
                         int openCount, LocalDate lastOccurrence, Map<String, Integer> byIssue) {}

    public static Set<String> countedFlags() {
        return WEIGHTS.keySet();
    }

    /**
     * @param workingDays expected working days per employee (empNo → days); an employee missing from
     *                    the map falls back to their own irregular days so the share never exceeds 100%
     */
    public static List<Ranked> rank(Collection<Occurrence> occurrences, Map<String, Integer> workingDays, int limit) {
        Map<String, List<Occurrence>> byEmp = new LinkedHashMap<>();
        for (Occurrence o : occurrences) {
            if (!WEIGHTS.containsKey(o.flagType())) continue;
            byEmp.computeIfAbsent(o.empNo(), k -> new ArrayList<>()).add(o);
        }

        List<Ranked> unranked = new ArrayList<>();
        for (Map.Entry<String, List<Occurrence>> e : byEmp.entrySet()) {
            List<Occurrence> list = e.getValue();
            Occurrence first = list.get(0);
            int score = 0;
            int open = 0;
            LocalDate last = null;
            Set<LocalDate> days = new HashSet<>();
            Map<String, Integer> byIssue = new LinkedHashMap<>();
            for (Occurrence o : list) {
                score += WEIGHTS.get(o.flagType());
                if (o.open()) open++;
                days.add(o.date());
                if (last == null || o.date().isAfter(last)) last = o.date();
                byIssue.merge(o.flagType(), 1, Integer::sum);
            }
            int working = Math.max(workingDays.getOrDefault(e.getKey(), 0), days.size());
            BigDecimal pct = BigDecimal.valueOf(days.size() * 100L)
                    .divide(BigDecimal.valueOf(working), 1, RoundingMode.HALF_UP);
            unranked.add(new Ranked(0, e.getKey(), first.empName(), first.department(), score,
                    days.size(), working, pct, open, last, byIssue));
        }

        unranked.sort(Comparator
                .comparingInt(Ranked::score).reversed()
                .thenComparing(Ranked::irregularPercent, Comparator.reverseOrder())
                .thenComparing(Ranked::empNo));

        List<Ranked> out = new ArrayList<>();
        int cap = limit > 0 ? Math.min(limit, unranked.size()) : unranked.size();
        for (int i = 0; i < cap; i++) {
            Ranked r = unranked.get(i);
            out.add(new Ranked(i + 1, r.empNo(), r.empName(), r.department(), r.score(), r.irregularDays(),
                    r.workingDays(), r.irregularPercent(), r.openCount(), r.lastOccurrence(), r.byIssue()));
        }
        return out;
    }
}
