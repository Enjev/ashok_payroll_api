package com.jeevantech.payroll.service.process.readiness;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Readiness - week off and holiday work warning")
class OffDayWorkMessageTest {

    // November 2026 has five Sundays: 1, 8, 15, 22, 29.
    private static final YearMonth NOV = YearMonth.of(2026, 11);
    private static final LocalDate AFTER = LocalDate.of(2026, 12, 9);

    private static LocalDate nov(int day) { return NOV.atDay(day); }

    @Test
    @DisplayName("says how many week offs were actually taken and which were worked")
    void weekOffsTaken() {
        assertThat(StandardReadinessChecks.weekOffMessage(NOV, AFTER, null, "Sunday",
                List.of(nov(8), nov(15)), List.of()))
                .isEqualTo("Took 3 of 5 week off(s), worked on 08 Nov, 15 Nov.");
    }

    @Test
    @DisplayName("week offs before joining or still to come are not counted")
    void onlyWeekOffsThatApply() {
        assertThat(StandardReadinessChecks.weekOffMessage(NOV, nov(23), nov(10), "Sunday",
                List.of(nov(15)), List.of()))
                .isEqualTo("Took 1 of 2 week off(s), worked on 15 Nov.");
    }

    @Test
    @DisplayName("a worked holiday is listed separately and a holiday Sunday is not counted as a week off")
    void holidays() {
        assertThat(StandardReadinessChecks.weekOffMessage(NOV, AFTER, null, "Sunday", List.of(nov(1)), List.of(nov(8))))
                .isEqualTo("Took 3 of 4 week off(s), worked on 01 Nov.");
        assertThat(StandardReadinessChecks.holidayMessage(List.of(nov(8))))
                .isEqualTo("Worked on 1 holiday(s): 08 Nov.");
    }
}
