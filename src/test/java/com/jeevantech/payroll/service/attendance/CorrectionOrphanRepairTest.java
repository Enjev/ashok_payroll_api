package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.service.attendance.CorrectionOrphanRepair.Action;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Repair of flagged days with no correction")
class CorrectionOrphanRepairTest {

    @Test
    @DisplayName("an unmatched-punch flag on a day with no punches is a leftover marker and is cleared")
    void emptyMarkerIsCleared() {
        assertThat(CorrectionOrphanRepair.classify("UNMATCHED_PUNCH", false)).isEqualTo(Action.CLEAR_EMPTY_MARKER);
    }

    @Test
    @DisplayName("an unmatched-punch flag on a day that does have punches is reviewed, not cleared")
    void unmatchedWithPunchesIsResynced() {
        assertThat(CorrectionOrphanRepair.classify("UNMATCHED_PUNCH", true)).isEqualTo(Action.RESYNC);
    }

    @Test
    @DisplayName("a missing punch-out or any other flag goes through the normal correction sync")
    void otherFlagsAreResynced() {
        assertThat(CorrectionOrphanRepair.classify("MISSED_OUT", false)).isEqualTo(Action.RESYNC);
        assertThat(CorrectionOrphanRepair.classify("MISSING_OUT_PUNCH", true)).isEqualTo(Action.RESYNC);
        assertThat(CorrectionOrphanRepair.classify("INSUFFICIENT_HOURS", true)).isEqualTo(Action.RESYNC);
        assertThat(CorrectionOrphanRepair.classify(null, false)).isEqualTo(Action.RESYNC);
    }
}
