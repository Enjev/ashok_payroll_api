package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.service.attendance.IrregularityScoring.Occurrence;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Irregularity ranking")
class IrregularityScoringTest {

    private static Occurrence occ(String emp, String flag, int day, boolean open) {
        return new Occurrence(emp, "Name " + emp, "Weaving", flag, LocalDate.of(2026, 9, day), open);
    }

    @Test
    @DisplayName("punch problems outweigh lateness, and uncounted flags are ignored")
    void weightsAndExclusions() {
        var ranked = IrregularityScoring.rank(List.of(
                occ("A", "MISSED_OUT", 1, true), occ("A", "UNMATCHED_PUNCH", 2, false),   // 6
                occ("B", "LATE_IN", 1, true), occ("B", "LATE_IN", 2, true), occ("B", "EARLY_OUT", 3, true), // 3
                occ("C", "OT_ABOVE_THRESHOLD", 1, true), occ("C", "HOLIDAY_PUNCH", 2, true)), // ignored
                Map.of("A", 26, "B", 26, "C", 26), 0);

        assertThat(ranked).extracting(IrregularityScoring.Ranked::empNo).containsExactly("A", "B");
        assertThat(ranked.get(0).score()).isEqualTo(6);
        assertThat(ranked.get(0).rank()).isEqualTo(1);
        assertThat(ranked.get(1).score()).isEqualTo(3);
    }

    @Test
    @DisplayName("same score: the larger share of working days ranks first")
    void tieBrokenByShareOfWorkingDays() {
        var ranked = IrregularityScoring.rank(List.of(
                occ("A", "MISSED_IN", 1, true), occ("B", "MISSED_IN", 1, true)),
                Map.of("A", 26, "B", 10), 0);

        assertThat(ranked.get(0).empNo()).isEqualTo("B");
        assertThat(ranked.get(0).irregularPercent()).hasToString("10.0");
    }

    @Test
    @DisplayName("two flags on one day count as one irregular day and the share never passes 100%")
    void distinctDaysAndCap() {
        var ranked = IrregularityScoring.rank(List.of(
                occ("A", "LATE_IN", 5, true), occ("A", "EARLY_OUT", 5, true)), Map.of(), 0);

        assertThat(ranked.get(0).score()).isEqualTo(2);
        assertThat(ranked.get(0).irregularDays()).isEqualTo(1);
        assertThat(ranked.get(0).irregularPercent()).hasToString("100.0");
        assertThat(ranked.get(0).byIssue()).containsEntry("LATE_IN", 1).containsEntry("EARLY_OUT", 1);
        assertThat(ranked.get(0).openCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("the limit trims the list after ranking")
    void limit() {
        var ranked = IrregularityScoring.rank(List.of(
                occ("A", "MISSED_IN", 1, true), occ("B", "LATE_IN", 1, true), occ("C", "LATE_IN", 2, true)),
                Map.of("A", 20, "B", 20, "C", 20), 2);
        assertThat(ranked).hasSize(2);
    }
}
