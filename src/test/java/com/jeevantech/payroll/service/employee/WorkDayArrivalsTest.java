package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.service.employee.WorkDayArrivals.Arrival;
import com.jeevantech.payroll.service.employee.WorkDayArrivals.Candidate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Work Management page lists who arrived for work on a date. These pin the rule it uses: the
 * real time of the arrival tap and the shift it came for decide the date, not the attendance date
 * the tap happened to be filed under.
 */
@DisplayName("Work Management — who arrived for work on a date")
class WorkDayArrivalsTest {

    private static final LocalDate MON = LocalDate.of(2026, 9, 21);
    private static final LocalDate TUE = MON.plusDays(1);

    private static final LocalTime SHIFT_1 = LocalTime.of(6, 0);
    private static final LocalTime SHIFT_2 = LocalTime.of(14, 0);
    private static final LocalTime NIGHT = LocalTime.of(22, 0);

    /** A day whose recorded arrival is {@code tap}, with any further linked taps after it. */
    private static Candidate day(String emp, LocalDate filedUnder, LocalTime shiftStart,
                                 LocalDateTime tap, LocalDateTime... moreTaps) {
        List<LocalDateTime> taps = new java.util.ArrayList<>();
        if (tap != null) taps.add(tap);
        taps.addAll(List.of(moreTaps));
        return new Candidate(emp, filedUnder, tap != null ? tap.toLocalTime() : null,
                shiftStart != null ? 1 : null, shiftStart != null ? "S" : null, shiftStart, taps);
    }

    /** A day that recorded no arrival, holding only these taps. */
    private static Candidate tapsOnly(String emp, LocalDate filedUnder, LocalTime shiftStart,
                                      LocalDateTime... taps) {
        return new Candidate(emp, filedUnder, null, 1, "S", shiftStart, List.of(taps));
    }

    @Test
    @DisplayName("a morning arrival filed under yesterday is listed today (12654)")
    void anArrivalFiledADayEarlyIsListedOnItsRealDate() {
        Candidate misfiled = day("12654", MON, SHIFT_1, TUE.atTime(5, 1, 56));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(misfiled))).containsKey("12654");
        assertThat(WorkDayArrivals.arrivedOn(MON, List.of(misfiled)))
                .as("and it is no longer shown under the date it was filed under")
                .isEmpty();
    }

    @Test
    @DisplayName("an ordinary morning arrival stays on its own date")
    void anOrdinaryArrivalStaysPut() {
        Map<String, Arrival> arrived = WorkDayArrivals.arrivedOn(TUE,
                List.of(day("10001", TUE, SHIFT_1, TUE.atTime(5, 44))));

        assertThat(arrived.get("10001").at()).isEqualTo(TUE.atTime(5, 44));
    }

    @Test
    @DisplayName("a night worker is listed on the night the shift started")
    void aNightArrivalBelongsToTheEvening() {
        Candidate night = day("13109", MON, NIGHT, MON.atTime(21, 42));

        assertThat(WorkDayArrivals.arrivedOn(MON, List.of(night))).containsKey("13109");
        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(night))).isEmpty();
    }

    @Test
    @DisplayName("a night worker arriving late after midnight still belongs to that night")
    void aLateNightArrivalAfterMidnightStaysOnTheNightBefore() {
        Candidate late = day("13109", MON, NIGHT, TUE.atTime(0, 30));

        assertThat(WorkDayArrivals.arrivedOn(MON, List.of(late))).containsKey("13109");
        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(late))).isEmpty();
    }

    @Test
    @DisplayName("an afternoon worker arriving early is listed that day")
    void anEarlyAfternoonArrivalStaysOnItsDate() {
        assertThat(WorkDayArrivals.arrivedOn(TUE,
                List.of(day("10089", TUE, SHIFT_2, TUE.atTime(13, 20))))).containsKey("10089");
    }

    @Test
    @DisplayName("someone with no shift is listed on the calendar date of the tap")
    void noShiftUsesTheCalendarDate() {
        Candidate unshifted = day("20001", MON, null, TUE.atTime(5, 30));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(unshifted))).containsKey("20001");
    }

    @Test
    @DisplayName("without a linked tap the stored arrival on its attendance date is used")
    void withoutTheTapTheStoredTimeStands() {
        Candidate noTap = new Candidate("10002", TUE, LocalTime.of(5, 50), 1, "S", SHIFT_1, List.of());

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(noTap)).get("10002").at())
                .isEqualTo(TUE.atTime(5, 50));
    }

    @Test
    @DisplayName("the day filed under the date keeps its own arrival, exactly as before")
    void theDayFiledUnderTheDateWins() {
        Candidate filedMonday = day("11236", MON, SHIFT_1, TUE.atTime(5, 40));
        Candidate filedTuesday = day("11236", TUE, SHIFT_1, TUE.atTime(5, 52));

        Map<String, Arrival> arrived = WorkDayArrivals.arrivedOn(TUE, List.of(filedMonday, filedTuesday));

        assertThat(arrived).hasSize(1);
        assertThat(arrived.get("11236").at())
                .as("a correctly filed day is never changed by a tap found elsewhere")
                .isEqualTo(TUE.atTime(5, 52));
    }

    @Test
    @DisplayName("a small-hours arrival for the morning shift is on that morning (12654)")
    void aSmallHoursArrivalGoesWithItsShift() {
        // 26 September: 01:54 on the IN reader, filed on the 25th's Shift-1 day, out at 14:10.
        Candidate smallHours = day("12654", MON, SHIFT_1, TUE.atTime(1, 54, 17));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(smallHours))).containsKey("12654");
        assertThat(WorkDayArrivals.arrivedOn(MON, List.of(smallHours))).isEmpty();
    }

    @Test
    @DisplayName("an evening tap far from its day's shift start stays where it was filed (11512)")
    void anEveningTapFarFromTheShiftKeepsItsFiling() {
        Candidate evening = day("11512", MON, SHIFT_1, MON.atTime(21, 37, 28));

        assertThat(WorkDayArrivals.arrivedOn(MON, List.of(evening))).containsKey("11512");
        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(evening))).isEmpty();
    }

    @Test
    @DisplayName("a day with no arrival at all is ignored")
    void noArrivalIsIgnored() {
        Candidate empty = new Candidate("10003", TUE, null, 1, "S", SHIFT_1, List.of());

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(empty))).isEmpty();
    }

    // ── Taps that are not the day's recorded arrival ─────────────────────────────────────────

    @Test
    @DisplayName("a morning arrival attached to yesterday's finished day is still listed (10923)")
    void anExtraArrivalOnACompleteDayIsListed() {
        // Production, 22 September: the 21st recorded 05:38 on the 21st as its arrival and 14:17 on
        // the 22nd as its departure; the 22nd's own 05:37 tap was attached to it as well.
        Candidate filedOn21st = day("10923", MON, SHIFT_1, MON.atTime(5, 38, 21),
                TUE.atTime(5, 37, 42), TUE.atTime(14, 17, 35));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(filedOn21st)).get("10923").at())
                .isEqualTo(TUE.atTime(5, 37, 42));
        assertThat(WorkDayArrivals.arrivedOn(MON, List.of(filedOn21st)).get("10923").at())
                .as("the 21st keeps its own arrival")
                .isEqualTo(MON.atTime(5, 38, 21));
    }

    @Test
    @DisplayName("a Shift-1 departure is never taken for an arrival")
    void aShiftOneDepartureIsNotAnArrival() {
        assertThat(WorkDayArrivals.arrivedOn(TUE,
                List.of(tapsOnly("12654", TUE, SHIFT_1, TUE.atTime(14, 7, 29))))).isEmpty();
    }

    @Test
    @DisplayName("a Shift-2 departure is never taken for an arrival")
    void aShiftTwoDepartureIsNotAnArrival() {
        assertThat(WorkDayArrivals.arrivedOn(TUE,
                List.of(tapsOnly("10089", TUE, SHIFT_2, TUE.atTime(22, 10))))).isEmpty();
    }

    @Test
    @DisplayName("a night-shift departure next morning is never taken for an arrival")
    void aNightDepartureIsNotAnArrival() {
        Candidate night = day("13109", MON, NIGHT, MON.atTime(21, 42), TUE.atTime(6, 10));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(night))).isEmpty();
        assertThat(WorkDayArrivals.arrivedOn(MON, List.of(night)).get("13109").at())
                .isEqualTo(MON.atTime(21, 42));
    }

    @Test
    @DisplayName("a Shift-2 worker's day is listed exactly as before")
    void aShiftTwoDayIsUnchanged() {
        Candidate afternoon = day("10089", TUE, SHIFT_2, TUE.atTime(13, 40), TUE.atTime(22, 5));

        Map<String, Arrival> arrived = WorkDayArrivals.arrivedOn(TUE, List.of(afternoon));
        assertThat(arrived.get("10089").at()).isEqualTo(TUE.atTime(13, 40));
        assertThat(WorkDayArrivals.arrivedOn(MON, List.of(afternoon))).isEmpty();
    }

    @Test
    @DisplayName("a Shift-1 departure from another date is never taken for an arrival")
    void aStrayDepartureIsNotAnArrival() {
        Candidate filedMonday = tapsOnly("12654", MON, SHIFT_1, TUE.atTime(14, 7, 29));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(filedMonday))).isEmpty();
    }

    @Test
    @DisplayName("a General-rostered worker's 05:55 stray arrival is listed (11862)")
    void aStrayArrivalOutsideTheRosterWindowIsListed() {
        // Production, 12 September: the 11th's day holds the 12th's 05:55 tap; the 12th's own day
        // has only the 18:01 departure. The roster says General-1 (08:30), the worker works earlier.
        LocalTime general1 = LocalTime.of(8, 30);
        Candidate filedOn11th = day("11862", MON, general1, MON.atTime(5, 54), TUE.atTime(5, 55, 25));
        Candidate ownDay = tapsOnly("11862", TUE, general1, TUE.atTime(18, 1, 28));

        Arrival a = WorkDayArrivals.arrivedOn(TUE, List.of(filedOn11th, ownDay)).get("11862");
        assertThat(a.at()).isEqualTo(TUE.atTime(5, 55, 25));
    }

    @Test
    @DisplayName("a morning tap linked to no day at all is listed, with the shift of the person's day")
    void anUnlinkedMorningTapIsListed() {
        Candidate unlinked = new Candidate("12001", null, null, null, null, null, List.of(TUE.atTime(5, 48)));
        Candidate ownDay = new Candidate("12001", TUE, null, 7, "Shift-1", SHIFT_1, List.of(TUE.atTime(14, 5)));

        Arrival a = WorkDayArrivals.arrivedOn(TUE, List.of(unlinked, ownDay)).get("12001");
        assertThat(a.at()).isEqualTo(TUE.atTime(5, 48));
        assertThat(a.shiftId()).as("borrowed so the machine can be assigned").isEqualTo(7);
    }

    @Test
    @DisplayName("a night worker's morning departure held by the night's day is never an arrival")
    void aNightDayNeverYieldsAStrayArrival() {
        Candidate night = day("13109", MON, NIGHT, MON.atTime(21, 42), TUE.atTime(6, 10), TUE.atTime(6, 12));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(night))).isEmpty();
    }

    @Test
    @DisplayName("a morning worker's day mislabelled as the night shift is still moved (12606)")
    void aMislabelledMorningDayIsStillMoved() {
        // Production, 17 September: 05:39 and 14:05 on the 17th, filed together as a Shift-3 day
        // on the 16th because the night shift took the early arrival.
        Candidate filedOn16th = day("12606", MON, NIGHT, TUE.atTime(5, 39, 7), TUE.atTime(14, 5, 53));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(filedOn16th)).get("12606").at())
                .isEqualTo(TUE.atTime(5, 39, 7));
        assertThat(WorkDayArrivals.arrivedOn(MON, List.of(filedOn16th))).isEmpty();
    }

    @Test
    @DisplayName("an arrival from another date's day shows the shift of the person's own day")
    void aMovedArrivalShowsTheOwnDayShift() {
        Candidate filedOn19th = new Candidate("11169", MON, LocalTime.of(5, 52, 57), 3, "Shift-3", NIGHT,
                List.of(TUE.atTime(5, 52, 57)));
        Candidate ownDay = new Candidate("11169", TUE, null, 5, "General-1", LocalTime.of(8, 30),
                List.of(TUE.atTime(18, 12, 3)));

        Arrival a = WorkDayArrivals.arrivedOn(TUE, List.of(filedOn19th, ownDay)).get("11169");
        assertThat(a.at()).isEqualTo(TUE.atTime(5, 52, 57));
        assertThat(a.shiftName()).isEqualTo("General-1");
    }

    @Test
    @DisplayName("a punch linked to no day lists a person with no attendance day, at any time")
    void anUnlinkedTapAloneIsListed() {
        for (LocalDateTime tap : List.of(TUE.atTime(0, 30), TUE.atTime(5, 48), TUE.atTime(13, 50), TUE.atTime(21, 45))) {
            Arrival a = WorkDayArrivals.arrivedOn(TUE, List.of(unlinked("12002", tap))).get("12002");
            assertThat(a).as(tap.toString()).isNotNull();
            assertThat(a.at()).isEqualTo(tap);
        }
    }

    @Test
    @DisplayName("an afternoon punch linked to no day lists a person whose day has no arrival")
    void anUnlinkedAfternoonTapIsListed() {
        Candidate ownDay = new Candidate("12003", TUE, null, 7, "Shift-2", SHIFT_2, List.of());

        Arrival a = WorkDayArrivals.arrivedOn(TUE,
                List.of(ownDay, unlinked("12003", TUE.atTime(13, 40)))).get("12003");
        assertThat(a.shiftId()).isEqualTo(7);
    }

    @Test
    @DisplayName("a night worker's unprocessed morning punch-out is not an arrival")
    void anUnlinkedNightDepartureIsNotAnArrival() {
        Candidate night = day("13109", MON, NIGHT, MON.atTime(21, 42));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(night, unlinked("13109", TUE.atTime(6, 10))))).isEmpty();
        assertThat(WorkDayArrivals.arrivedOn(TUE,
                List.of(unlinked("13110", MON.atTime(21, 40), TUE.atTime(6, 5))))).isEmpty();
    }

    @Test
    @DisplayName("an unprocessed evening punch-out after a recorded arrival does not count as a new arrival")
    void anUnlinkedEveningDepartureKeepsTheRecordedArrival() {
        Candidate morning = day("10001", TUE, SHIFT_1, TUE.atTime(5, 50));

        Arrival a = WorkDayArrivals.arrivedOn(TUE,
                List.of(morning, unlinked("10001", TUE.atTime(14, 5)))).get("10001");
        assertThat(a.at()).isEqualTo(TUE.atTime(5, 50));
    }

    @Test
    @DisplayName("back for the night after a punched-out day is an arrival")
    void anUnlinkedTapAfterADepartureIsAnArrival() {
        assertThat(WorkDayArrivals.arrivedOn(TUE,
                List.of(unlinked("10002", TUE.atTime(6, 0), TUE.atTime(14, 0), TUE.atTime(21, 50)))).get("10002").at())
                .isEqualTo(TUE.atTime(6, 0));
        assertThat(WorkDayArrivals.arrivedOn(TUE,
                List.of(unlinked("10003", MON.atTime(6, 0), MON.atTime(14, 0), TUE.atTime(13, 0)))).get("10003").at())
                .isEqualTo(TUE.atTime(13, 0));
    }

    private static Candidate unlinked(String emp, LocalDateTime... taps) {
        return new Candidate(emp, null, null, null, null, null, List.of(taps));
    }

    @Test
    @DisplayName("the same second on two dates: the tap on the day's own date is its arrival (13176)")
    void aRepeatedTimeOfDayPrefersTheDaysOwnDate() {
        Candidate filedOn21st = day("13176", MON, SHIFT_1, MON.atTime(5, 47, 14),
                TUE.atTime(5, 47, 14), TUE.atTime(14, 34, 55));

        assertThat(WorkDayArrivals.arrivedOn(MON, List.of(filedOn21st)).get("13176").at())
                .isEqualTo(MON.atTime(5, 47, 14));
        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(filedOn21st)).get("13176").at())
                .isEqualTo(TUE.atTime(5, 47, 14));
    }

    @Test
    @DisplayName("an own-date morning tap counts when the day's recorded arrival is another date's (13231)")
    void anOwnMorningTapCountsWhenTheRecordedArrivalMovedAway() {
        Candidate filedOn15th = new Candidate("13231", MON, LocalTime.of(5, 47, 28), 2, "Shift-2", SHIFT_2,
                List.of(MON.atTime(6, 2, 6), MON.atTime(14, 28, 3), TUE.atTime(5, 47, 28), TUE.atTime(14, 32)));

        assertThat(WorkDayArrivals.arrivedOn(MON, List.of(filedOn15th)).get("13231").at())
                .isEqualTo(MON.atTime(6, 2, 6));
        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(filedOn15th)).get("13231").at())
                .isEqualTo(TUE.atTime(5, 47, 28));
    }

    @Test
    @DisplayName("a small-hours arrival attached to the previous finished day shift is listed (11825)")
    void aSmallHoursStrayAfterADayShiftIsListed() {
        Candidate filedOn24th = new Candidate("11825", MON, LocalTime.of(5, 49, 15), 1, "S", SHIFT_1,
                List.of(MON.atTime(5, 49, 15), MON.atTime(18, 31, 3), TUE.atTime(1, 44, 54)),
                LocalTime.of(18, 31, 3));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(filedOn24th)).get("11825").at())
                .isEqualTo(TUE.atTime(1, 44, 54));
    }

    @Test
    @DisplayName("a twelve-hour night worker's morning departure is never an arrival (10388)")
    void aLongNightDepartureIsNotAnArrival() {
        Candidate night = day("10388", MON, SHIFT_1, MON.atTime(17, 30, 6), TUE.atTime(6, 9, 4));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(night))).isEmpty();
    }

    @Test
    @DisplayName("a late Shift-2 departure after midnight is never an arrival (11998)")
    void aLateAfternoonShiftDepartureIsNotAnArrival() {
        Candidate afternoon = day("11998", MON, SHIFT_2, MON.atTime(13, 51, 6), TUE.atTime(0, 23, 31));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(afternoon))).isEmpty();
    }

    @Test
    @DisplayName("a quick return after a finished Shift-2 day is an arrival (13074)")
    void aQuickReturnAfterAnAfternoonShiftIsAnArrival() {
        // 13:30 in, 22:19 out on the 12th, back at 05:25 on the 13th — under 16 hours from the
        // afternoon arrival, but hours after that day's departure.
        Candidate filedOn12th = new Candidate("13074", MON, LocalTime.of(13, 30, 42), 2, "Shift-2", SHIFT_2,
                List.of(MON.atTime(13, 30, 42), MON.atTime(22, 19, 2), TUE.atTime(5, 25, 37)),
                LocalTime.of(22, 19, 2));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(filedOn12th)).get("13074").at())
                .isEqualTo(TUE.atTime(5, 25, 37));
    }

    @Test
    @DisplayName("a repeat tap just after the departure is not an arrival")
    void aRepeatTapAtTheDepartureIsNotAnArrival() {
        Candidate night = new Candidate("13109", MON, LocalTime.of(21, 42), 3, "Shift-3", NIGHT,
                List.of(MON.atTime(21, 42), TUE.atTime(6, 10), TUE.atTime(6, 40)), LocalTime.of(6, 10));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(night))).isEmpty();
    }

    @Test
    @DisplayName("a double shift's own punch-out, 16+ hours after arrival, is never an arrival (10535)")
    void aLongDaysOwnDepartureIsNotAnArrival() {
        // Production, 26-27 September: 08:26 in, 17:37 out, 22:31 in, 02:50 out — the 02:50 is the
        // day's recorded departure, 18 hours after its arrival.
        Candidate day = new Candidate("10535", MON, LocalTime.of(8, 26), 5, "General-1", LocalTime.of(8, 30),
                List.of(MON.atTime(8, 26), MON.atTime(17, 37), MON.atTime(22, 31), TUE.atTime(2, 50)),
                LocalTime.of(2, 50));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(day))).isEmpty();
    }

    @Test
    @DisplayName("an arrival recorded as the previous day's punch-out still counts (11780)")
    void anArrivalMisrecordedAsThePunchOutCounts() {
        // 15th: 08:20 in; the 16th's 06:02 arrival was paired onto the 15th as its departure, 22h on.
        // Nothing precedes it for most of a day, so it starts a stint rather than closing one.
        Candidate day = new Candidate("11780", MON, LocalTime.of(8, 20, 39), 5, "General-1", LocalTime.of(8, 30),
                List.of(MON.atTime(8, 20, 39), TUE.atTime(6, 2, 45), TUE.atTime(6, 2, 51)),
                LocalTime.of(6, 2, 51));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(day)).get("11780").at())
                .isEqualTo(TUE.atTime(6, 2, 45));
    }

    @Test
    @DisplayName("a night stint's punch-out after an afternoon arrival is not an arrival (12802)")
    void aDoubleShiftsNightPunchOutIsNotAnArrival() {
        Candidate day = new Candidate("12802", MON, LocalTime.of(13, 48), 2, "Shift-2", SHIFT_2,
                List.of(MON.atTime(13, 48), MON.atTime(21, 45), TUE.atTime(6, 9)), LocalTime.of(6, 9));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(day))).isEmpty();
    }

    // ── The reader decides first ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("a tap on an OUT reader is never an arrival, however it is timed (11968)")
    void anOutReaderTapIsNeverAnArrival() {
        Candidate day = new Candidate("11968", MON, LocalTime.of(10, 45, 16), 2, "Shift-2", SHIFT_2,
                List.of(MON.atTime(10, 45, 16), TUE.atTime(3, 1, 43), TUE.atTime(3, 1, 46)), LocalTime.of(3, 1, 46),
                java.util.Set.of(MON.atTime(10, 45, 16)), java.util.Set.of(TUE.atTime(3, 1, 43), TUE.atTime(3, 1, 46)));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(day))).isEmpty();
    }

    @Test
    @DisplayName("a tap on an IN reader after an evening punch-out is an arrival (12999)")
    void anInReaderTapAfterAnEveningPunchOutIsAnArrival() {
        // 16th: 05:24 in, 18:02 out, then the 17th's 04:23 arrival on the IN reader and 14:26 out.
        // The 18:02 is at night by the clock, but the reader says it was a punch-out.
        Candidate day = new Candidate("12999", MON, LocalTime.of(5, 24, 5), 1, "Shift-1", SHIFT_1,
                List.of(MON.atTime(5, 24, 5), MON.atTime(18, 2, 4), TUE.atTime(4, 23, 16), TUE.atTime(14, 32, 36)),
                LocalTime.of(14, 32, 36),
                java.util.Set.of(MON.atTime(5, 24, 5), TUE.atTime(4, 23, 16)),
                java.util.Set.of(MON.atTime(18, 2, 4), TUE.atTime(14, 32, 36)));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(day)).get("12999").at()).isEqualTo(TUE.atTime(4, 23, 16));
    }

    @Test
    @DisplayName("on a two-way reader, a repeat tap seconds later is the same tap (11515)")
    void aRepeatTapOnATwoWayReaderIsTheSameTap() {
        Candidate day = new Candidate("11515", MON, LocalTime.of(9, 44, 52), 5, "General-2", LocalTime.of(9, 0),
                List.of(MON.atTime(9, 44, 52), MON.atTime(20, 25, 42), TUE.atTime(5, 22, 29), TUE.atTime(5, 22, 31)),
                LocalTime.of(5, 22, 31));

        assertThat(WorkDayArrivals.arrivedOn(TUE, List.of(day))).as("both taps end the 20:25 stint").isEmpty();
    }
}
