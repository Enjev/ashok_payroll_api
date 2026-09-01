package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterShift;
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
}
