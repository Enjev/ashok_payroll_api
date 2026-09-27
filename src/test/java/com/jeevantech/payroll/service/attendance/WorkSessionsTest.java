package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.service.attendance.WorkSessions.Day;
import com.jeevantech.payroll.service.attendance.WorkSessions.Kind;
import com.jeevantech.payroll.service.attendance.WorkSessions.Tap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A day is the time actually at work, not its first arrival to its last departure. Cases are
 * production's, 26 September.
 */
@DisplayName("Work sessions — only time at work counts")
class WorkSessionsTest {

    private static final LocalDate D = LocalDate.of(2026, 9, 26);

    private static Tap in(int day, int h, int m)   { return new Tap(D.plusDays(day).atTime(h, m), Kind.IN); }
    private static Tap out(int day, int h, int m)  { return new Tap(D.plusDays(day).atTime(h, m), Kind.OUT); }
    private static Tap free(int day, int h, int m) { return new Tap(D.plusDays(day).atTime(h, m), Kind.FREE); }

    @Test
    @DisplayName("an ordinary day is one session, first arrival to last departure")
    void anOrdinaryDayIsOneSession() {
        Day day = WorkSessions.of(List.of(in(0, 5, 44), in(0, 5, 45), out(0, 14, 10), out(0, 14, 11)));

        assertThat(day.isSplit()).isFalse();
        assertThat(day.firstIn()).isEqualTo(D.atTime(5, 44));
        assertThat(day.lastOut()).isEqualTo(D.atTime(14, 11));
        assertThat(day.workedMinutes()).isEqualTo(8 * 60 + 27);
    }

    @Test
    @DisplayName("two stints with a gap: the gap is not work (10535)")
    void aReturnAfterLeavingSplitsTheDay() {
        Day day = WorkSessions.of(List.of(in(0, 8, 26), out(0, 17, 37), in(0, 22, 31), out(1, 2, 50)));

        assertThat(day.sessions()).hasSize(2);
        assertThat(day.workedMinutes()).as("9h11 + 4h19, not 18h24").isEqualTo(551 + 259);
        assertThat(day.firstIn()).isEqualTo(D.atTime(8, 26));
        assertThat(day.lastOut()).isEqualTo(D.plusDays(1).atTime(2, 50));
    }

    @Test
    @DisplayName("a morning stint never punched out, then a night: only the night counts (13176)")
    void anUnclosedStintCountsNothing() {
        Day day = WorkSessions.of(List.of(in(0, 5, 44), in(0, 21, 46), out(1, 6, 5)));

        assertThat(day.sessions()).hasSize(2);
        assertThat(day.hasOpenSession()).isTrue();
        assertThat(day.sessions().get(0).isClosed()).isFalse();
        assertThat(day.workedMinutes()).as("the night only, 8h19").isEqualTo(8 * 60 + 19);
    }

    @Test
    @DisplayName("a short step out does not split the day")
    void aShortStepOutDoesNotSplit() {
        Day day = WorkSessions.of(List.of(in(0, 8, 30), out(0, 12, 30), in(0, 13, 15), out(0, 17, 30)));

        assertThat(day.isSplit()).isFalse();
        assertThat(day.workedMinutes()).isEqualTo(9 * 60);
    }

    @Test
    @DisplayName("a second tap on the IN reader within the shift does not split the day")
    void aRepeatArrivalWithinTheShiftDoesNotSplit() {
        Day day = WorkSessions.of(List.of(in(0, 5, 44), in(0, 9, 0), out(0, 14, 10)));

        assertThat(day.isSplit()).isFalse();
        assertThat(day.workedMinutes()).isEqualTo(8 * 60 + 26);
    }

    @Test
    @DisplayName("two-way reader taps never split a day, whatever the gaps")
    void twoWayTapsNeverSplit() {
        Day day = WorkSessions.of(List.of(free(0, 8, 26), free(0, 17, 37), free(0, 22, 31), free(1, 2, 50)));

        assertThat(day.isSplit()).isFalse();
        assertThat(day.firstIn()).isEqualTo(D.atTime(8, 26));
        assertThat(day.lastOut()).isEqualTo(D.plusDays(1).atTime(2, 50));
    }

    @Test
    @DisplayName("a night shift across midnight is one session")
    void aNightShiftIsOneSession() {
        Day day = WorkSessions.of(List.of(in(0, 21, 42), out(1, 6, 10)));

        assertThat(day.isSplit()).isFalse();
        assertThat(day.workedMinutes()).isEqualTo(8 * 60 + 28);
    }

    @Test
    @DisplayName("a day with only an arrival has one open session and no worked time")
    void anArrivalAloneIsOpen() {
        Day day = WorkSessions.of(List.of(in(0, 5, 44)));

        assertThat(day.sessions()).hasSize(1);
        assertThat(day.hasOpenSession()).isTrue();
        assertThat(day.workedMinutes()).isZero();
    }

    @Test
    @DisplayName("no taps, no sessions")
    void noTaps() {
        assertThat(WorkSessions.of(List.of()).sessions()).isEmpty();
    }
}
