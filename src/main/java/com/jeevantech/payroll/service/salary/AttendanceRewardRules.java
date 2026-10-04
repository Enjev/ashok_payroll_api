package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.master.MasterAttendanceReward;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;

/**
 * Picks the attendance-reward band for an employee.
 *
 * <p>Product decision: bands are separate and an employee earns ONE reward. If legacy data still has
 * overlapping bands, the most specific one is used (the highest lower bound, then the narrowest
 * range) instead of paying every band that happens to contain the leave count.</p>
 */
public final class AttendanceRewardRules {

    private AttendanceRewardRules() { }

    /** The single band containing {@code totalLeaves}, or null when none does. */
    public static MasterAttendanceReward select(List<MasterAttendanceReward> bands, BigDecimal totalLeaves) {
        if (bands == null || totalLeaves == null) return null;
        return bands.stream()
                .filter(r -> r.getMinLeaves() != null && r.getMaxLeaves() != null)
                .filter(r -> totalLeaves.compareTo(r.getMinLeaves()) >= 0 && totalLeaves.compareTo(r.getMaxLeaves()) <= 0)
                .max(Comparator.comparing(MasterAttendanceReward::getMinLeaves)
                        .thenComparing(r -> r.getMaxLeaves().subtract(r.getMinLeaves()), Comparator.reverseOrder()))
                .orElse(null);
    }
}
