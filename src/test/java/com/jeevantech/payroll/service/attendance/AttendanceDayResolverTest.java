package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendRawPunch;
import com.jeevantech.payroll.entity.tams.EmpShiftRoster;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpShiftRosterRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@DisplayName("Which attendance day a punch belongs to")
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AttendanceDayResolverTest {

    @Mock private EmpShiftRosterRepository rosterRepository;
    @Mock private EmpAttendDailySummaryRepository dailySummaryRepository;
    @Mock private MasterShiftRepository shiftRepository;

    private AttendanceDayResolver resolver;

    private static final String EMP = "E1";
    private static final LocalDate MON = LocalDate.of(2026, 8, 17);
    private static final LocalDate TUE = MON.plusDays(1);

    /** 22:00 -> 06:00 next day, 2h early-in, 2h late-out. */
    private static final MasterShift NIGHT = MasterShift.builder()
            .shiftId(1).shiftCode("NIGHT")
            .startTime(LocalTime.of(22, 0)).endTime(LocalTime.of(6, 0)).isNextDay(true)
            .workDurationMins(420).breakDurationMins(60)
            .earlyInMins(120).lateOutMins(120).isActive(true)
            .build();

    /** 06:00 -> 14:00, 2h early-in, 2h late-out. */
    private static final MasterShift MORNING = MasterShift.builder()
            .shiftId(2).shiftCode("MORNING")
            .startTime(LocalTime.of(6, 0)).endTime(LocalTime.of(14, 0)).isNextDay(false)
            .workDurationMins(450).breakDurationMins(30)
            .earlyInMins(120).lateOutMins(120).isActive(true)
            .build();

    /** 09:00 -> 18:00, the ordinary general shift. */
    private static final MasterShift GENERAL = MasterShift.builder()
            .shiftId(3).shiftCode("GEN")
            .startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(18, 0)).isNextDay(false)
            .workDurationMins(480).breakDurationMins(60)
            .earlyInMins(120).lateOutMins(360).isActive(true)
            .build();

    @BeforeEach
    void setUp() {
        resolver = new AttendanceDayResolver(rosterRepository, dailySummaryRepository, shiftRepository);
        when(rosterRepository.findCurrentRosterByEmployee(anyString(), any())).thenReturn(Optional.empty());
        when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(anyString(), any())).thenReturn(Optional.empty());
        when(shiftRepository.findByIsActiveTrue()).thenReturn(List.of(NIGHT, MORNING, GENERAL));
    }

    private void rosterOn(LocalDate date, MasterShift shift) {
        when(rosterRepository.findCurrentRosterByEmployee(EMP, date)).thenReturn(Optional.of(
                EmpShiftRoster.builder()
                        .employee(EmpMaster.builder().empNo(EMP).build())
                        .shift(shift)
                        .effectiveFrom(date.minusMonths(1))
                        .build()));
    }

    @Nested
    @DisplayName("The 06:00 attendance day, when no shift claims the punch")
    class CalendarFallback {

        @Test
        @DisplayName("06:00 to 06:00 is one working day")
        void boundaryIsSixAm() {
            assertThat(AttendanceDayResolver.calendarDayOf(MON.atTime(6, 0))).isEqualTo(MON);
            assertThat(AttendanceDayResolver.calendarDayOf(MON.atTime(23, 59))).isEqualTo(MON);
            assertThat(AttendanceDayResolver.calendarDayOf(TUE.atTime(0, 1))).isEqualTo(MON);
            assertThat(AttendanceDayResolver.calendarDayOf(TUE.atTime(5, 59))).isEqualTo(MON);
            assertThat(AttendanceDayResolver.calendarDayOf(TUE.atTime(6, 0))).isEqualTo(TUE);
        }

        @Test
        @DisplayName("an employee with no roster falls on the 06:00 day, not the calendar date")
        void unrosteredEmployeeUsesTheBoundary() {
            // 02:00 Tuesday is Monday night's work, not the start of Tuesday.
            assertThat(resolver.resolve(EMP, TUE.atTime(2, 0), "OUT")).isEqualTo(MON);
            assertThat(resolver.resolve(EMP, TUE.atTime(9, 0), "IN")).isEqualTo(TUE);
        }
    }

    @Nested
    @DisplayName("A rostered shift window claims the punch")
    class ShiftWindows {

        @Test
        @DisplayName("a night shift's punch-out after midnight belongs to the day it started")
        void nightShiftOutBelongsToTheStartDay() {
            rosterOn(MON, NIGHT);
            assertThat(resolver.resolve(EMP, MON.atTime(22, 10), "IN")).isEqualTo(MON);
            assertThat(resolver.resolve(EMP, TUE.atTime(5, 50), "OUT")).isEqualTo(MON);
        }

        @Test
        @DisplayName("overtime past 06:00 still belongs to the night shift's own day")
        void nightShiftOvertimePastTheBoundaryStaysPut() {
            rosterOn(MON, NIGHT);
            // 06:00 end + 120m late-out reaches 08:00 Tuesday. This is the case a hard 06:00
            // boundary gets wrong: it would split one shift across two days and flag both.
            assertThat(resolver.resolve(EMP, TUE.atTime(6, 30), "OUT")).isEqualTo(MON);
            assertThat(resolver.resolve(EMP, TUE.atTime(7, 59), "OUT")).isEqualTo(MON);
        }

        @Test
        @DisplayName("beyond the late-out tolerance the punch falls back to the 06:00 day")
        void pastTheWindowTheBoundaryTakesOver() {
            rosterOn(MON, NIGHT);
            assertThat(resolver.resolve(EMP, TUE.atTime(9, 0), "OUT")).isEqualTo(TUE);
        }

        @Test
        @DisplayName("a rostered early arrival belongs to its own shift's day")
        void earlyInIsClaimedByTheShift() {
            rosterOn(TUE, MORNING);
            // 06:00 start - 120m early-in reaches 04:00, which is before the 06:00 boundary.
            assertThat(resolver.resolve(EMP, TUE.atTime(4, 30), "IN")).isEqualTo(TUE);
            assertThat(resolver.resolve(EMP, TUE.atTime(5, 45), "IN")).isEqualTo(TUE);
        }

        @Test
        @DisplayName("a late arrival within the shift is that shift's day")
        void lateInIsStillTheSameDay() {
            rosterOn(TUE, GENERAL);
            assertThat(resolver.resolve(EMP, TUE.atTime(10, 40), "IN")).isEqualTo(TUE);
        }
    }

    @Nested
    @DisplayName("Two windows overlap — a departure closes, an arrival opens")
    class OverlappingWindows {

        @BeforeEach
        void nightThenMorning() {
            // The mixed-shift case: Monday night 22:00-06:00 (window to 08:00 Tue) and Tuesday
            // morning 06:00-14:00 (window from 04:00 Tue). 04:00-08:00 Tuesday is claimed by both.
            rosterOn(MON, NIGHT);
            rosterOn(TUE, MORNING);
        }

        @Test
        @DisplayName("an OUT in the overlap closes the night shift that is still open")
        void outClosesTheEarlierShift() {
            assertThat(resolver.resolve(EMP, TUE.atTime(6, 30), "OUT")).isEqualTo(MON);
            assertThat(resolver.resolve(EMP, TUE.atTime(5, 30), "OUT")).isEqualTo(MON);
        }

        @Test
        @DisplayName("an IN in the overlap opens the shift whose start is nearer")
        void inOpensTheNearerShift() {
            // 05:45 is 15 minutes from Tuesday's 06:00 start and hours from Monday's 22:00 one.
            assertThat(resolver.resolve(EMP, TUE.atTime(5, 45), "IN")).isEqualTo(TUE);
            assertThat(resolver.resolve(EMP, TUE.atTime(6, 5), "IN")).isEqualTo(TUE);
        }

        @Test
        @DisplayName("an IN late on Monday evening still opens Monday's night shift")
        void mondayEveningInOpensMonday() {
            assertThat(resolver.resolve(EMP, MON.atTime(21, 50), "IN")).isEqualTo(MON);
        }
    }

    @Nested
    @DisplayName("Shifts with no tolerance configured")
    class Defaults {

        @Test
        @DisplayName("a shift with null windows uses the 2h early-in / 6h late-out defaults")
        void nullWindowsUseDefaults() {
            MasterShift bare = MasterShift.builder()
                    .shiftId(9).shiftCode("BARE")
                    .startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(18, 0))
                    .isNextDay(false).workDurationMins(480).isActive(true)
                    .build();
            rosterOn(TUE, bare);

            assertThat(AttendanceDayResolver.earlyInMinsOf(bare)).isEqualTo(120);
            assertThat(AttendanceDayResolver.lateOutMinsOf(bare)).isEqualTo(360);
            assertThat(resolver.resolve(EMP, TUE.atTime(7, 30), "IN")).isEqualTo(TUE);
            assertThat(resolver.resolve(EMP, TUE.atTime(23, 30), "OUT")).isEqualTo(TUE);
        }

        @Test
        @DisplayName("an end time before the start is read as crossing midnight even without the flag")
        void legacyNextDayShiftWithoutTheFlag() {
            MasterShift legacy = MasterShift.builder()
                    .shiftId(10).shiftCode("LEGACY")
                    .startTime(LocalTime.of(22, 0)).endTime(LocalTime.of(6, 0))
                    .isNextDay(false)                     // never set on older rows
                    .workDurationMins(420).lateOutMins(120).earlyInMins(120).isActive(true)
                    .build();
            rosterOn(MON, legacy);

            assertThat(AttendanceDayResolver.coreEnd(MON, legacy)).isEqualTo(TUE.atTime(6, 0));
            assertThat(resolver.resolve(EMP, TUE.atTime(6, 30), "OUT")).isEqualTo(MON);
        }
    }

    @Nested
    @DisplayName("Punches older than a day")
    class LongLookBack {

        @Test
        @DisplayName("a shift with more than a day of tolerance can still claim its punch")
        void reachesBackTwoDaysWhenNothingElseClaims() {
            MasterShift marathon = MasterShift.builder()
                    .shiftId(11).shiftCode("LONG")
                    .startTime(LocalTime.of(8, 0)).endTime(LocalTime.of(20, 0)).isNextDay(false)
                    .workDurationMins(660).earlyInMins(60).lateOutMins(1800)  // 30h of late-out
                    .isActive(true)
                    .build();
            rosterOn(MON, marathon);

            // Two calendar days later, inside Monday's window. The old resolver looked back exactly
            // one day and silently attributed this to today.
            assertThat(resolver.resolve(EMP, MON.plusDays(2).atTime(1, 0), "OUT")).isEqualTo(MON);
        }
    }

    @Nested
    @DisplayName("Dynamic Shifts from Daily Summary (No Roster)")
    class DynamicShifts {

        @Test
        @DisplayName("an early morning OUT punch pulls the dynamically assigned night shift from yesterday's summary")
        void pullsShiftFromDailySummaryWhenRosterIsMissing() {
            // No roster exists for the employee.
            // But they punched IN at 22:00 yesterday, so the system dynamically assigned the NIGHT shift 
            // and saved it to their daily summary.
            com.jeevantech.payroll.entity.tams.EmpAttendDailySummary mondaySummary = 
                com.jeevantech.payroll.entity.tams.EmpAttendDailySummary.builder()
                    .attendDate(MON)
                    .shift(NIGHT)
                    .build();
            
            when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, MON))
                .thenReturn(Optional.of(mondaySummary));

            // The employee punches OUT at 06:30 on Tuesday (past the strict 06:00 boundary).
            // Without the fix, this would fall to Tuesday. With the fix, it pulls the shift from the summary
            // and uses the shift's lateOut window to claim the punch for Monday!
            LocalDateTime outPunch = TUE.atTime(6, 30);
            
            LocalDate resolvedDay = resolver.resolve(EMP, outPunch, "OUT");
            
            assertThat(resolvedDay).isEqualTo(MON);
        }

        @Test
        @DisplayName("an un-rostered employee arriving early for morning shift (05:30 AM) is claimed by today's shift window")
        void unrosteredMorningArrivalClaimsToday() {
            // Employee has NO roster and NO existing daily summary yet on Tuesday.
            // Arrives at 05:35 AM for the 06:00 AM Morning Shift.
            // Because 05:35 AM is inside the active Morning Shift window (04:00 - 16:00),
            // it must resolve to Tuesday (today), NOT fall back to Monday's 06:00 boundary!
            LocalDateTime inPunch = TUE.atTime(5, 35);
            LocalDate resolvedDay = resolver.resolve(EMP, inPunch, "IN");

            assertThat(resolvedDay).isEqualTo(TUE);
        }

        @Test
        @DisplayName("an un-rostered employee leaving night shift at 05:35 AM is claimed by yesterday's shift window")
        void unrosteredNightDepartureClaimsYesterday() {
            // Employee punches OUT at 05:35 AM on Tuesday morning.
            // Monday's active Night shift (22:00-06:00) window covers 20:00 Mon to 08:00 Tue.
            // Because direction is OUT, it closes Monday's night shift.
            LocalDateTime outPunch = TUE.atTime(5, 35);
            LocalDate resolvedDay = resolver.resolve(EMP, outPunch, "OUT");

            assertThat(resolvedDay).isEqualTo(MON);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  Cross-day punch theft
    //
    //  The mill's Shift-1 opens its window at 05:15 (06:00 start, 45 minutes early-in) and the day
    //  crew clock in from about 05:30. The old rule asked only whether the stored IN was before
    //  06:00 and, if so, assumed it belonged to the NEXT morning — correct for a night shift, wrong
    //  for these people. That pushed the day's 16-hour catch-up window to roughly 21:30 the
    //  following day, so day D claimed day D+1's afternoon departure; and resolve() hands an OUT to
    //  the EARLIEST day that claims it.
    //
    //  Measured on production, 1-22 September: 3,364 OUT punches and 756 IN punches filed a day
    //  early, and ~900 "missing punch-out" corrections a month raised against days whose departure
    //  had been taken by the day before.
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Cross-day theft — a day must not take the next day's punches")
    class CrossDayTheft {

        /** Production Shift-1: 06:00-14:00, window opens 05:15. */
        private final MasterShift MILL_DAY = MasterShift.builder()
                .shiftId(11).shiftCode("ds")
                .startTime(LocalTime.of(6, 0)).endTime(LocalTime.of(14, 0)).isNextDay(false)
                .graceInTime(LocalTime.of(6, 5)).graceOutTime(LocalTime.of(13, 55))
                .workDurationMins(480).breakDurationMins(0)
                .earlyInMins(45).lateOutMins(45).isActive(true)
                .build();

        private void summaryOn(LocalDate date, MasterShift shift, LocalTime firstIn, LocalTime lastOut) {
            when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, date))
                    .thenReturn(Optional.of(
                            com.jeevantech.payroll.entity.tams.EmpAttendDailySummary.builder()
                                    .attendDate(date).shift(shift)
                                    .firstInTime(firstIn).lastOutTime(lastOut)
                                    .build()));
        }

        @Test
        @DisplayName("an early arrival does not let the day reach into tomorrow afternoon")
        void earlyArrivalDoesNotStretchIntoTheNextDay() {
            // Monday: clocked in 05:30, still waiting for a departure.
            rosterOn(MON, MILL_DAY);
            rosterOn(TUE, MILL_DAY);
            summaryOn(MON, MILL_DAY, LocalTime.of(5, 30), null);

            // Tuesday afternoon's departure. It belongs to Tuesday.
            LocalDate day = resolver.resolve(EMP, TUE.atTime(14, 15), "OUT");

            assertThat(day)
                    .as("05:30 is after Shift-1's 05:15 opening, so Monday stays on its own day "
                            + "and must not claim Tuesday's departure")
                    .isEqualTo(TUE);
        }

        @Test
        @DisplayName("a day that already has a departure stops claiming punches altogether")
        void aClosedDayClaimsNothingFurther() {
            rosterOn(MON, MILL_DAY);
            rosterOn(TUE, MILL_DAY);
            // Monday is complete: in AND out.
            summaryOn(MON, MILL_DAY, LocalTime.of(5, 30), LocalTime.of(14, 20));

            LocalDate day = resolver.resolve(EMP, TUE.atTime(14, 15), "OUT");

            assertThat(day)
                    .as("a finished day has nothing to wait for and must not cast a 16-hour net "
                            + "over the following afternoon")
                    .isEqualTo(TUE);
        }

        @Test
        @DisplayName("the night shift still collects its own morning departure")
        void nightShiftKeepsItsMorningDeparture() {
            // The case the 16-hour reach was built for, and it must survive the fix.
            rosterOn(MON, NIGHT);
            rosterOn(TUE, NIGHT);
            summaryOn(MON, NIGHT, LocalTime.of(22, 5), null);

            LocalDate day = resolver.resolve(EMP, TUE.atTime(6, 5), "OUT");

            assertThat(day)
                    .as("a 22:05 start belongs to Monday, so Tuesday's 06:05 departure closes it")
                    .isEqualTo(MON);
        }

        @Test
        @DisplayName("a night shift whose stored IN reads after midnight still rolls forward")
        void nightShiftStoredAfterMidnightStillRollsForward() {
            // Here the plusDays(1) is genuinely right: the stored 02:00 IN happened on Tuesday
            // morning but belongs to Monday's night shift. The pivot must keep that working —
            // 02:00 IS before the night shift's 20:00 opening.
            rosterOn(MON, NIGHT);
            rosterOn(TUE, NIGHT);
            summaryOn(MON, NIGHT, LocalTime.of(2, 0), null);

            LocalDate day = resolver.resolve(EMP, TUE.atTime(9, 0), "OUT");

            assertThat(day)
                    .as("Monday's night shift is still open and reaches Tuesday morning")
                    .isEqualTo(MON);
        }

        @Test
        @DisplayName("the next morning's arrival is not dragged back a day either")
        void theNextMorningsArrivalStaysWhereItBelongs() {
            // The IN-side of the same defect: 756 arrivals were filed a day early in September.
            rosterOn(MON, MILL_DAY);
            rosterOn(TUE, MILL_DAY);
            summaryOn(MON, MILL_DAY, LocalTime.of(5, 30), null);

            LocalDate day = resolver.resolve(EMP, TUE.atTime(17, 30), "IN");

            assertThat(day).isEqualTo(TUE);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  Rostered to one shift, working another
    //
    //  The mill moves workers between shifts to hold a minimum crew and the roster does not follow.
    //  On 25 September production filed the 05:36 arrival of employees 10089 and 12775 (rostered
    //  to the afternoon shift) and the 05:55 arrival of 11061 (rostered General-1) against the
    //  PREVIOUS day: no assigned window would take the punch, so it fell to the 06:00 rule. Their
    //  real day was left with a departure and no arrival — 33 MISSED_IN corrections that day, most
    //  of them ANOMALY, which the monthly total counts as absent plus loss of pay.
    //
    //  The shifts below are production's own: 45-minute early-in and late-out on all of them.
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Rostered to one shift, working another")
    class CrossShiftWorking {

        private final MasterShift DS = MasterShift.builder()
                .shiftId(21).shiftCode("ds").startTime(LocalTime.of(6, 0)).endTime(LocalTime.of(14, 0))
                .isNextDay(false).earlyInMins(45).lateOutMins(45).isActive(true).build();
        private final MasterShift G1 = MasterShift.builder()
                .shiftId(22).shiftCode("g1").startTime(LocalTime.of(8, 30)).endTime(LocalTime.of(17, 30))
                .isNextDay(false).earlyInMins(45).lateOutMins(45).isActive(true).build();
        private final MasterShift HS = MasterShift.builder()
                .shiftId(23).shiftCode("HS").startTime(LocalTime.of(14, 0)).endTime(LocalTime.of(22, 0))
                .isNextDay(false).earlyInMins(45).lateOutMins(45).isActive(true).build();
        private final MasterShift FS = MasterShift.builder()
                .shiftId(24).shiftCode("FS").startTime(LocalTime.of(22, 0)).endTime(LocalTime.of(6, 0))
                .isNextDay(true).earlyInMins(45).lateOutMins(45).isActive(true).build();

        @BeforeEach
        void productionShifts() {
            when(shiftRepository.findByIsActiveTrue()).thenReturn(List.of(DS, G1, HS, FS));
        }

        private void openDay(LocalDate date, MasterShift shift, LocalTime firstIn) {
            when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, date))
                    .thenReturn(Optional.of(com.jeevantech.payroll.entity.tams.EmpAttendDailySummary
                            .builder().attendDate(date).shift(shift).firstInTime(firstIn).build()));
        }

        @Test
        @DisplayName("an afternoon-rostered worker's 05:36 arrival stays on its own day (10089)")
        void earlyArrivalForAnotherShiftStaysOnItsDay() {
            rosterOn(MON, HS);
            rosterOn(TUE, HS);

            assertThat(resolver.resolve(EMP, TUE.atTime(5, 36), "IN"))
                    .as("Shift-2 opens at 13:15 and will not take it, but Shift-1 opens at 05:15")
                    .isEqualTo(TUE);
        }

        @Test
        @DisplayName("a General-rostered worker's 05:55 arrival stays on its own day (11061)")
        void generalRosteredEarlyArrivalStaysOnItsDay() {
            rosterOn(MON, G1);
            rosterOn(TUE, G1);

            assertThat(resolver.resolve(EMP, TUE.atTime(5, 55), "IN")).isEqualTo(TUE);
        }

        @Test
        @DisplayName("and the same worker's afternoon departure joins it on that day")
        void theDepartureLandsWithTheArrival() {
            rosterOn(MON, HS);
            rosterOn(TUE, HS);
            openDay(TUE, HS, LocalTime.of(5, 36));

            assertThat(resolver.resolve(EMP, TUE.atTime(14, 15), "OUT")).isEqualTo(TUE);
        }

        @Test
        @DisplayName("a night worker's morning departure still closes the night before")
        void nightShiftDepartureIsNotStolenByTheMorningShift() {
            // The risk the fallback introduces: at 06:20 Shift-1's window on TUESDAY also accepts
            // the punch, so two days now compete for it. A departure must close the oldest shift
            // still standing open, which is Monday night's — the case production had right before
            // the fallback existed (employee 13109) and must still have right after it.
            rosterOn(MON, FS);
            rosterOn(TUE, FS);
            openDay(MON, FS, LocalTime.of(21, 42));

            assertThat(resolver.resolve(EMP, TUE.atTime(6, 20), "OUT"))
                    .as("Monday's open night shift takes it, not Tuesday's morning window")
                    .isEqualTo(MON);
        }

        @Test
        @DisplayName("a night worker's own arrival still starts the night shift")
        void nightShiftArrivalIsUnaffected() {
            rosterOn(MON, FS);
            rosterOn(TUE, FS);

            assertThat(resolver.resolve(EMP, MON.atTime(21, 42), "IN")).isEqualTo(MON);
        }

        @Test
        @DisplayName("the active shifts come from the cache when one is wired")
        void usesTheCachedShiftsWhenAvailable() {
            ActiveShiftProvider provider = org.mockito.Mockito.mock(ActiveShiftProvider.class);
            when(provider.activeShifts()).thenReturn(List.of(DS, G1, HS, FS));
            AttendanceDayResolver cached = new AttendanceDayResolver(
                    rosterRepository, dailySummaryRepository, shiftRepository, provider);
            rosterOn(MON, HS);
            rosterOn(TUE, HS);

            assertThat(cached.resolve(EMP, TUE.atTime(5, 36), "IN")).isEqualTo(TUE);
            org.mockito.Mockito.verify(provider, org.mockito.Mockito.atLeastOnce()).activeShifts();
            org.mockito.Mockito.verify(shiftRepository, org.mockito.Mockito.never()).findByIsActiveTrue();
        }

        // ── The 16-hour reach of a day with no punch-out ─────────────────────────────────────
        //
        //  An open day may take a departure up to 16 hours after its arrival. The arrival is stored
        //  as a time of day only, and the code used to guess its date from the ROSTERED shift: an
        //  arrival before the roster window opened was read as the next morning. For a worker
        //  rostered to the afternoon who came in at 05:36 and forgot to clock out, that turned a
        //  reach ending at 21:36 the same day into one ending at 21:36 the next day — long enough
        //  to steal the next afternoon's departure. The linked taps carry their real timestamps,
        //  so the arrival is now read from them.

        private void openDayWithTaps(LocalDate date, MasterShift shift, LocalTime firstIn,
                                     LocalDateTime... taps) {
            List<EmpAttendRawPunch> linked = new java.util.ArrayList<>();
            for (LocalDateTime t : taps) linked.add(EmpAttendRawPunch.builder().punchTime(t).build());
            when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, date))
                    .thenReturn(Optional.of(EmpAttendDailySummary.builder()
                            .attendDate(date).shift(shift).firstInTime(firstIn)
                            .punches(linked).build()));
        }

        @Test
        @DisplayName("a forgotten punch-out does not let yesterday take today's afternoon departure")
        void anOpenCrossShiftDayDoesNotReachIntoTomorrow() {
            rosterOn(MON, HS);
            rosterOn(TUE, HS);
            openDayWithTaps(MON, HS, LocalTime.of(5, 36), MON.atTime(5, 36));

            assertThat(resolver.resolve(EMP, TUE.atTime(14, 10), "OUT"))
                    .as("Monday's reach ends at 21:36 Monday; this is Tuesday's shift")
                    .isEqualTo(TUE);
        }

        @Test
        @DisplayName("the same holds for a worker with no shift at all")
        void anOpenUnrosteredDayDoesNotReachIntoTomorrow() {
            when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, MON))
                    .thenReturn(Optional.of(EmpAttendDailySummary.builder()
                            .attendDate(MON).firstInTime(LocalTime.of(5, 36))
                            .punches(new java.util.ArrayList<>(List.of(
                                    EmpAttendRawPunch.builder().punchTime(MON.atTime(5, 36)).build())))
                            .build()));

            assertThat(resolver.resolve(EMP, TUE.atTime(14, 10), "OUT")).isEqualTo(TUE);
        }

        @Test
        @DisplayName("an orphan departure linked before the arrival does not shorten the reach (12654)")
        void theReachIsMeasuredFromTheRecordedArrivalNotTheEarliestTap() {
            // Production shape from 21-22 September: Monday holds a lone 14:24 departure, then
            // the 05:01 Tuesday arrival was filed onto it. Measured from 14:24 Monday the reach
            // would end 06:24 Tuesday and drop the 14:07 departure; measured from the arrival it
            // runs to 21:01 Tuesday and the pair completes.
            rosterOn(MON, HS);
            rosterOn(TUE, HS);
            openDayWithTaps(MON, HS, LocalTime.of(5, 1, 56),
                    MON.atTime(14, 24), TUE.atTime(5, 1, 56));

            assertThat(resolver.resolve(EMP, TUE.atTime(14, 7, 29), "OUT")).isEqualTo(MON);
        }

        @Test
        @DisplayName("a night shift whose first tap was after midnight still reaches the next day")
        void aNightArrivalAfterMidnightStillReachesForward() {
            // Stored 02:00 on Monday's night shift. The real tap is Tuesday 02:00, so the reach
            // runs to Tuesday 18:00 and a late departure at 10:00 still closes Monday's night.
            rosterOn(MON, FS);
            rosterOn(TUE, FS);
            openDayWithTaps(MON, FS, LocalTime.of(2, 0), TUE.atTime(2, 0));

            assertThat(resolver.resolve(EMP, TUE.atTime(10, 0), "OUT")).isEqualTo(MON);
        }

        @Test
        @DisplayName("without linked taps the old estimate is used, unchanged")
        void withoutLinkedTapsTheEstimateStands() {
            rosterOn(MON, FS);
            rosterOn(TUE, FS);
            openDay(MON, FS, LocalTime.of(2, 0));

            assertThat(resolver.resolve(EMP, TUE.atTime(10, 0), "OUT"))
                    .as("02:00 is before the night window opens, so it is read as Tuesday 02:00")
                    .isEqualTo(MON);
        }

        @Test
        @DisplayName("taps that cannot be loaded fall back to the estimate instead of failing")
        void unloadableTapsFallBackToTheEstimate() {
            rosterOn(MON, FS);
            rosterOn(TUE, FS);
            EmpAttendDailySummary detached = org.mockito.Mockito.mock(EmpAttendDailySummary.class);
            when(detached.getAttendDate()).thenReturn(MON);
            when(detached.getShift()).thenReturn(FS);
            when(detached.getFirstInTime()).thenReturn(LocalTime.of(2, 0));
            when(detached.getPunches()).thenThrow(
                    new org.hibernate.LazyInitializationException("could not initialize proxy"));
            when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, MON))
                    .thenReturn(Optional.of(detached));

            assertThat(resolver.resolve(EMP, TUE.atTime(10, 0), "OUT")).isEqualTo(MON);
        }
    }
}
