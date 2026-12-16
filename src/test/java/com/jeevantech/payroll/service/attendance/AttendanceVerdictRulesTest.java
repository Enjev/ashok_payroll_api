package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.ManualAttendanceRequest;
import com.jeevantech.payroll.dto.request.tams.PunchRequest;
import com.jeevantech.payroll.dto.request.tams.ShiftRosterRequest;
import com.jeevantech.payroll.dto.response.tams.AttendanceSummaryResponse;
import java.math.BigDecimal;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpPermission;
import com.jeevantech.payroll.entity.tams.EmpShiftRoster;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.master.MasterHolidayRepository;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendRawPunchRepository;
import com.jeevantech.payroll.repository.tams.EmpLeaveRequestRepository;
import com.jeevantech.payroll.repository.tams.EmpPermissionRepository;
import com.jeevantech.payroll.repository.tams.EmpShiftRosterRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The rules that decide what a day is worth: the four-hour half-day floor, the two-hour permission
 * cap, the worked-holiday premium, and the guards on writing a day or a roster row by hand.
 */
@DisplayName("Attendance verdict rules")
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AttendanceVerdictRulesTest {

    @Mock private EmpMasterRepository empMasterRepository;
    @Mock private MasterBranchRepository branchRepository;
    @Mock private MasterShiftRepository shiftRepository;
    @Mock private MasterHolidayRepository holidayRepository;
    @Mock private EmpShiftRosterRepository shiftRosterRepository;
    @Mock private EmpAttendDailySummaryRepository dailySummaryRepository;
    @Mock private EmpAttendRawPunchRepository punchRepository;
    @Mock private EmpPermissionRepository permissionRepository;
    @Mock private EmpLeaveRequestRepository leaveRequestRepository;
    @Mock private EmpJobDetailRepository jobDetailRepository;
    @Mock private AttendanceDeviceRepository attendanceDeviceRepository;
    @Mock private PunchDirectionResolver punchDirectionResolver;
    @Mock private AttendanceDayResolver attendanceDayResolver;
    @Mock private AttendanceDecideService attendanceDecideService;

    @InjectMocks private AttendanceService attendanceService;

    private static final String EMP = "E1";
    private static final LocalDate DAY = LocalDate.of(2026, 8, 17);   // a Monday

    private EmpMaster employee;
    private MasterBranch branch;

    /** 09:00–18:00, 60m break, 480 expected. */
    private static final MasterShift GENERAL = MasterShift.builder()
            .shiftId(1).shiftCode("GEN")
            .startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(18, 0)).isNextDay(false)
            .workDurationMins(480).breakDurationMins(60)
            .graceInTime(LocalTime.of(9, 15)).graceOutTime(LocalTime.of(17, 45))
            .earlyInMins(120).lateOutMins(360).isActive(true)
            .build();

    /** 22:00–06:00, 60m break, 420 expected — half of it is 3.5h, under the flat 4h floor. */
    private static final MasterShift NIGHT = MasterShift.builder()
            .shiftId(2).shiftCode("NIGHT")
            .startTime(LocalTime.of(22, 0)).endTime(LocalTime.of(6, 0)).isNextDay(true)
            .workDurationMins(420).breakDurationMins(60)
            .earlyInMins(120).lateOutMins(120).isActive(true)
            .build();

    @BeforeEach
    void setUp() {
        AttendanceTestWiring.useRealResolvers(punchDirectionResolver, attendanceDayResolver,
                attendanceDeviceRepository, shiftRosterRepository, dailySummaryRepository);

        branch = MasterBranch.builder().branchId(1).build();
        employee = EmpMaster.builder().empNo(EMP).empName("Test").status("ACTIVE").build();
        employee.setJobDetail(EmpJobDetail.builder()
                .employee(employee).branch(branch).weekOffDay("SUNDAY")
                .dateOfJoining(DAY.minusYears(1)).build());

        when(empMasterRepository.findById(EMP)).thenReturn(Optional.of(employee));
        when(empMasterRepository.findByEmpNoWithJobDetail(EMP)).thenReturn(Optional.of(employee));
        when(branchRepository.findById(1)).thenReturn(Optional.of(branch));
        when(jobDetailRepository.findByEmployee_EmpNo(EMP)).thenReturn(Optional.of(employee.getJobDetail()));
        when(holidayRepository.isHoliday(anyInt(), any())).thenReturn(false);
        when(leaveRequestRepository.findApprovedLeaveOnDate(anyString(), any())).thenReturn(Optional.empty());
        when(permissionRepository.findByEmployeeEmpNoAndReqDateAndStatus(anyString(), any(), anyString()))
                .thenReturn(List.of());
        when(shiftRepository.findByIsActiveTrue()).thenReturn(List.of(GENERAL, NIGHT));
        when(dailySummaryRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(anyString(), any()))
                .thenReturn(Optional.empty());
        rosterOn(GENERAL);
    }

    private void rosterOn(MasterShift shift) {
        when(shiftRosterRepository.findCurrentRosterByEmployee(anyString(), any()))
                .thenReturn(Optional.of(EmpShiftRoster.builder()
                        .employee(employee).shift(shift).branch(branch)
                        .effectiveFrom(DAY.minusMonths(1)).build()));
    }

    private void permissionOf(int mins, LocalTime from, LocalTime to) {
        when(permissionRepository.findByEmployeeEmpNoAndReqDateAndStatus(anyString(), any(), anyString()))
                .thenReturn(List.of(EmpPermission.builder()
                        .reqType("PERMISSION").durationMins(mins)
                        .fromTime(from).toTime(to).status("APPROVED").build()));
    }

    /** Runs a full day through the engine and returns the stored summary. */
    private EmpAttendDailySummary day(LocalTime in, LocalTime out) {
        attendanceService.recordPunch(PunchRequest.builder()
                .empNo(EMP).branchId(1).punchDirection("IN")
                .punchTime(DAY.atTime(in)).deviceId("BOTH-1").build());

        // recordPunch persists nothing in a unit test, so replay the pair onto one summary the way
        // the real transaction would: the second punch lands on the summary the first one created.
        var captured = org.mockito.ArgumentCaptor.forClass(EmpAttendDailySummary.class);
        verify(dailySummaryRepository, org.mockito.Mockito.atLeastOnce()).save(captured.capture());
        EmpAttendDailySummary summary = captured.getValue();

        when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, DAY))
                .thenReturn(Optional.of(summary));

        boolean crossesMidnight = !out.isAfter(in);
        attendanceService.recordPunch(PunchRequest.builder()
                .empNo(EMP).branchId(1).punchDirection("OUT")
                .punchTime(crossesMidnight ? DAY.plusDays(1).atTime(out) : DAY.atTime(out))
                .deviceId("BOTH-1").build());

        return summary;
    }

    // GENERAL: 09:00-18:00, grace in 09:15, grace out 17:45, 480 expected after the 60m break.
    @Nested
    @DisplayName("The grace windows")
    class GraceWindows {

        @Test
        @DisplayName("in and out on the grace times is a full day")
        void bothSidesInsideGrace() {
            var summary = day(LocalTime.of(9, 15), LocalTime.of(17, 45));

            assertThat(summary.getStatus()).isEqualTo("PRESENT");
            assertThat(summary.getTotalWorkHours()).isEqualByComparingTo("7.50");
            assertThat(summary.getOvertimeMins()).isZero();
            assertThat(summary.getIsLateEntry()).isFalse();
            assertThat(summary.getIsEarlyExit()).isFalse();
        }

        @Test
        @DisplayName("a minute past grace in forgives nothing on the arrival")
        void arrivalPastGrace() {
            var summary = day(LocalTime.of(9, 16), LocalTime.of(18, 0));

            assertThat(summary.getStatus()).isEqualTo("HALF_DAY");
        }

        @Test
        @DisplayName("a minute before grace out forgives nothing on the departure")
        void departureBeforeGrace() {
            var summary = day(LocalTime.of(9, 0), LocalTime.of(17, 44));

            assertThat(summary.getStatus()).isEqualTo("HALF_DAY");
        }
    }

    @Nested
    @DisplayName("One attendance per day")
    class OneAttendancePerDay {

        private ManualAttendanceRequest entry() {
            return ManualAttendanceRequest.builder()
                    .empNo(EMP).branchId(1).attendDate(DAY).status("PRESENT")
                    .inTime(LocalTime.of(18, 0)).outTime(LocalTime.of(20, 0)).build();
        }

        @Test
        @DisplayName("a day with an in and an out refuses a second entry and points to overtime")
        void secondEntryIsRefused() {
            when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, DAY))
                    .thenReturn(Optional.of(EmpAttendDailySummary.builder().shift(GENERAL)
                            .firstInTime(LocalTime.of(9, 0)).lastOutTime(LocalTime.of(18, 0)).build()));

            assertThatThrownBy(() -> attendanceService.validateManualAttendance(entry()))
                    .hasMessageContaining("already recorded")
                    .hasMessageContaining("overtime");
        }

        @Test
        @DisplayName("a day missing its out time can still be filled in")
        void missingPunchCanBeFilled() {
            when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, DAY))
                    .thenReturn(Optional.of(EmpAttendDailySummary.builder()
                            .firstInTime(LocalTime.of(9, 0)).build()));

            assertThat(attendanceService.validateManualAttendance(entry())).isEqualTo("PRESENT");
        }
    }

    @Nested
    @DisplayName("Out in the middle of the day")
    class MiddayExit {

        private final LocalDate day = DAY;

        private long shortBy(LocalTime out, LocalTime back, long creditedMins) {
            return AttendanceService.shortAfterMiddayExit(GENERAL, List.of(
                    new WorkSessions.Tap(day.atTime(9, 0), WorkSessions.Kind.IN),
                    new WorkSessions.Tap(day.atTime(out), WorkSessions.Kind.OUT),
                    new WorkSessions.Tap(day.atTime(back), WorkSessions.Kind.IN),
                    new WorkSessions.Tap(day.atTime(18, 0), WorkSessions.Kind.OUT)), creditedMins, 480);
        }

        @Test
        @DisplayName("an exit beyond the break leaves the day short by the difference")
        void shortByTheTimeBeyondTheBreak() {
            assertThat(shortBy(LocalTime.of(11, 0), LocalTime.of(12, 30), 480)).isEqualTo(30);
        }

        @Test
        @DisplayName("a lunch no longer than the break counts nothing")
        void lunchCountsNothing() {
            assertThat(shortBy(LocalTime.of(13, 0), LocalTime.of(14, 0), 480)).isZero();
        }

        @Test
        @DisplayName("time made up by staying late is not short")
        void madeUpTimeIsNotShort() {
            assertThat(shortBy(LocalTime.of(11, 0), LocalTime.of(12, 30), 510)).isZero();
        }
    }

    @Nested
    @DisplayName("Punch seconds")
    class PunchSeconds {

        @Test
        @DisplayName("a day that reads as a full shift in hours and minutes is present")
        void secondsDoNotCostAMinute() {
            var summary = day(LocalTime.of(9, 0, 50), LocalTime.of(18, 0, 10));

            assertThat(summary.getStatus()).isEqualTo("PRESENT");
            assertThat(summary.getTotalWorkHours()).isEqualByComparingTo("8.00");
        }
    }

    @Nested
    @DisplayName("The four-hour half-day floor")
    class HalfDayFloor {

        @Test
        @DisplayName("a full shift is present")
        void fullShiftIsPresent() {
            assertThat(day(LocalTime.of(9, 5), LocalTime.of(18, 20)).getStatus()).isEqualTo("PRESENT");
        }

        @Test
        @DisplayName("five hours worked on an eight-hour shift is a half day")
        void fiveHoursIsAHalfDay() {
            // 11:00-17:00 = 360 - 60 break = 300 attended, ratio 0.625
            assertThat(day(LocalTime.of(11, 0), LocalTime.of(17, 0)).getStatus()).isEqualTo("HALF_DAY");
        }

        @Test
        @DisplayName("exactly four hours attended still qualifies")
        void fourHoursExactlyQualifies() {
            // 12:00-17:00 = 300 - 60 = 240 attended, exactly the floor, ratio 0.5
            assertThat(day(LocalTime.of(12, 0), LocalTime.of(17, 0)).getStatus()).isEqualTo("HALF_DAY");
        }

        @Test
        @DisplayName("under four hours attended is not a half day")
        void underFourHoursIsNotAHalfDay() {
            // 14:00-18:00 = 240 - 60 = 180 attended, ratio 0.375
            assertThat(day(LocalTime.of(14, 0), LocalTime.of(18, 0)).getStatus()).isNotEqualTo("HALF_DAY");
        }

        @Test
        @DisplayName("the floor is flat, so 3.5h on a seven-hour night shift is not a half day")
        void floorIsFlatNotProportional() {
            rosterOn(NIGHT);
            // 22:00-02:30 = 270 - 60 = 210 attended. Ratio is 0.5 of a 420-minute shift, which the
            // old proportional-only rule accepted; the flat four-hour floor does not.
            EmpAttendDailySummary s = day(LocalTime.of(22, 0), LocalTime.of(2, 30));
            assertThat(s.getStatus()).isNotEqualTo("HALF_DAY");
        }

        @Test
        @DisplayName("a night shift crossing midnight is measured across the boundary")
        void nightShiftIsMeasuredAcrossMidnight() {
            rosterOn(NIGHT);
            // 22:10 -> 06:20 next day = 490 - 60 break = 430 against 420 expected
            EmpAttendDailySummary s = day(LocalTime.of(22, 10), LocalTime.of(6, 20));
            assertThat(s.getStatus()).isEqualTo("PRESENT");
            assertThat(s.getTotalWorkHours().doubleValue()).isEqualTo(430.0 / 60, org.assertj.core.data.Offset.offset(0.02));
        }
    }

    @Nested
    @DisplayName("Permission: two hours a day, and never the reason a day becomes a half day")
    class PermissionRules {

        @Test
        @DisplayName("permission tops a short day up to a full one")
        void permissionCompletesAFullDay() {
            permissionOf(120, LocalTime.of(16, 0), LocalTime.of(18, 0));
            // 09:00-16:00 = 420 - 60 = 360 attended, + 120 permission = 480 -> ratio 1.0
            assertThat(day(LocalTime.of(9, 0), LocalTime.of(16, 0)).getStatus()).isEqualTo("PRESENT");
        }

        @Test
        @DisplayName("a day short on worked time is a plain HALF_DAY, never HALF_DAY_PERMISSION")
        void permissionNoLongerNamesTheDay() {
            permissionOf(120, LocalTime.of(16, 0), LocalTime.of(18, 0));
            // 11:00-16:00 = 300 - 60 = 240 attended, + 120 = 360 -> ratio 0.75
            EmpAttendDailySummary s = day(LocalTime.of(11, 0), LocalTime.of(16, 0));
            assertThat(s.getStatus()).isEqualTo("HALF_DAY");
            assertThat(s.getStatus()).isNotEqualTo("HALF_DAY_PERMISSION");
        }

        @Test
        @DisplayName("permission cannot lift a day over the half-day floor by itself")
        void permissionCannotBuyAHalfDay() {
            permissionOf(120, LocalTime.of(16, 0), LocalTime.of(18, 0));
            // 13:00-16:00 = 180 - 60 = 120 attended, + 120 permission = 240.
            // Ratio clears 0.5, but only 120 minutes were actually attended.
            assertThat(day(LocalTime.of(13, 0), LocalTime.of(16, 0)).getStatus()).isNotEqualTo("HALF_DAY");
        }

        @Test
        @DisplayName("an approval beyond two hours is credited at the cap only")
        void permissionIsCappedAtTwoHours() {
            permissionOf(300, LocalTime.of(13, 0), LocalTime.of(18, 0));   // 5h, pre-cap approval
            // 09:00-13:00 = 240 - 60 = 180 attended. With 300 credited the ratio would reach 1.0;
            // capped at 120 it reaches 300/480 = 0.625, and 180 attended is under the floor.
            EmpAttendDailySummary s = day(LocalTime.of(9, 0), LocalTime.of(13, 0));
            assertThat(s.getStatus()).isNotEqualTo("PRESENT");
            assertThat(s.getStatus()).isNotEqualTo("HALF_DAY");
        }

        @Test
        @DisplayName("permission covering the arrival window clears the late flag")
        void permissionCoversLateArrival() {
            permissionOf(60, LocalTime.of(9, 0), LocalTime.of(10, 0));
            EmpAttendDailySummary s = day(LocalTime.of(9, 50), LocalTime.of(18, 10));
            assertThat(s.getIsLateEntry()).isFalse();
        }

        @Test
        @DisplayName("without permission the same arrival is late")
        void withoutPermissionTheArrivalIsLate() {
            assertThat(day(LocalTime.of(9, 50), LocalTime.of(18, 10)).getIsLateEntry()).isTrue();
        }
    }

    @Nested
    @DisplayName("A worked holiday earns the premium")
    class WorkedHoliday {

        @Test
        @DisplayName("a holiday with a qualifying day becomes HOLIDAY_WORKED")
        void holidayWithWorkIsPromoted() {
            when(holidayRepository.isHoliday(anyInt(), any())).thenReturn(true);
            EmpAttendDailySummary s = day(LocalTime.of(9, 0), LocalTime.of(18, 5));
            assertThat(s.getStatus()).isEqualTo("HOLIDAY_WORKED");
        }

        @Test
        @DisplayName("no overtime is added on top of the doubled day rate")
        void noOvertimeOnAWorkedHoliday() {
            when(holidayRepository.isHoliday(anyInt(), any())).thenReturn(true);
            EmpAttendDailySummary s = day(LocalTime.of(8, 0), LocalTime.of(21, 0));
            assertThat(s.getStatus()).isEqualTo("HOLIDAY_WORKED");
            assertThat(s.getOvertimeMins()).isZero();
        }

        @Test
        @DisplayName("a token appearance on a holiday stays an ordinary holiday")
        void shortHolidayAppearanceIsNotPromoted() {
            when(holidayRepository.isHoliday(anyInt(), any())).thenReturn(true);
            // 16:00-18:00 = 120 - 60 = 60 attended, well under the four-hour floor
            assertThat(day(LocalTime.of(16, 0), LocalTime.of(18, 0)).getStatus()).isEqualTo("HOLIDAY");
        }

        @Test
        @DisplayName("the holiday survives the single-punch recompute in between")
        void holidaySurvivesTheIntermediateRecompute() {
            // Regression: the first punch arrives alone and the IN-only branch used to overwrite the
            // status with PRESENT or ANOMALY. The flag that preserves a holiday was then read back
            // from that overwritten column, so by the time the OUT punch arrived the holiday was gone
            // — no HOLIDAY_PUNCH, no premium, and the day paid as ordinary attendance.
            when(holidayRepository.isHoliday(anyInt(), any())).thenReturn(true);

            attendanceService.recordPunch(PunchRequest.builder()
                    .empNo(EMP).branchId(1).punchDirection("IN")
                    .punchTime(DAY.atTime(9, 0)).deviceId("BOTH-1").build());

            var captured = org.mockito.ArgumentCaptor.forClass(EmpAttendDailySummary.class);
            verify(dailySummaryRepository, org.mockito.Mockito.atLeastOnce()).save(captured.capture());
            EmpAttendDailySummary summary = captured.getValue();

            // Mid-day, with only the arrival recorded, it is still a holiday — not an anomaly.
            assertThat(summary.getStatus()).isEqualTo("HOLIDAY");
            assertThat(summary.getActionType()).isNotEqualTo("MISSING_OUT_PUNCH");

            when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, DAY))
                    .thenReturn(Optional.of(summary));
            attendanceService.recordPunch(PunchRequest.builder()
                    .empNo(EMP).branchId(1).punchDirection("OUT")
                    .punchTime(DAY.atTime(18, 0)).deviceId("BOTH-1").build());

            assertThat(summary.getStatus()).isEqualTo("HOLIDAY_WORKED");
        }

        @Test
        @DisplayName("a week off worked stays a week off — there is no premium status for it")
        void weekOffIsNotPromoted() {
            LocalDate sunday = LocalDate.of(2026, 8, 16);
            when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, sunday))
                    .thenReturn(Optional.empty());
            attendanceService.refreshDailyAttendance(EMP, sunday);
            var captured = org.mockito.ArgumentCaptor.forClass(EmpAttendDailySummary.class);
            verify(dailySummaryRepository, org.mockito.Mockito.atLeastOnce()).save(captured.capture());
            assertThat(captured.getValue().getStatus()).isEqualTo("WEEK_OFF");
        }
    }

    @Nested
    @DisplayName("Writing a day by hand")
    class ManualEntry {

        @Test
        @DisplayName("an unknown status is refused instead of quietly dropping the day")
        void unknownStatusIsRejected() {
            assertThatThrownBy(() -> attendanceService.recordManualAttendance(
                    ManualAttendanceRequest.builder()
                            .empNo(EMP).attendDate(DAY).status("PRESNET").build()))
                    .isInstanceOf(ValidationException.class)
                    .hasMessageContaining("Unknown attendance status");

            verify(dailySummaryRepository, never()).save(any());
        }

        @Test
        @DisplayName("every status the engine itself produces is accepted")
        void engineStatusesAreAssignable() {
            assertThat(AttendanceService.ASSIGNABLE_STATUSES)
                    .contains("PRESENT", "ABSENT", "ANOMALY", "LEAVE", "ON_DUTY",
                              "HOLIDAY", "HOLIDAY_WORKED", "WEEK_OFF",
                              "HALF_DAY", "HALF_DAY_LEAVE", "HALF_DAY_ON_DUTY");
        }

        @Test
        @DisplayName("the punch times the operator entered are stored on the day")
        void manualTimesAreRecorded() {
            EmpAttendDailySummary existing = EmpAttendDailySummary.builder()
                    .employee(employee).branch(branch).attendDate(DAY)
                    .shift(GENERAL).status("ABSENT").build();
            when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, DAY))
                    .thenReturn(Optional.of(existing));

            attendanceService.recordManualAttendance(ManualAttendanceRequest.builder()
                    .empNo(EMP).attendDate(DAY).status("PRESENT")
                    .inTime(LocalTime.of(9, 0)).outTime(LocalTime.of(18, 0))
                    .remarks("device down").build());

            // Previously the override was applied before the punches, so updateDailySummary returned
            // early and these three columns stayed null — a status against a blank row.
            assertThat(existing.getFirstInTime()).isEqualTo(LocalTime.of(9, 0));
            assertThat(existing.getLastOutTime()).isEqualTo(LocalTime.of(18, 0));
            assertThat(existing.getTotalWorkHours()).isNotNull();
            assertThat(existing.getTotalWorkHours().doubleValue()).isEqualTo(8.0);
            assertThat(existing.getIsManualOverride()).isTrue();
        }

        @Test
        @DisplayName("overtime under an hour is kept, not silently zeroed")
        void shortManualOvertimeSurvives() {
            EmpAttendDailySummary existing = EmpAttendDailySummary.builder()
                    .employee(employee).branch(branch).attendDate(DAY)
                    .shift(GENERAL).status("ABSENT").build();
            when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, DAY))
                    .thenReturn(Optional.of(existing));

            attendanceService.recordManualAttendance(ManualAttendanceRequest.builder()
                    .empNo(EMP).attendDate(DAY).status("PRESENT")
                    .inTime(LocalTime.of(9, 0)).outTime(LocalTime.of(18, 45))
                    .overtimeMins(45).build());

            assertThat(existing.getOvertimeMins()).isEqualTo(45);
        }

        @Test
        @DisplayName("a manual day is not recomputed away")
        void manualDayIsProtectedFromRecompute() {
            EmpAttendDailySummary overridden = EmpAttendDailySummary.builder()
                    .employee(employee).branch(branch).attendDate(DAY)
                    .shift(GENERAL).status("ON_DUTY").isManualOverride(true)
                    .firstInTime(LocalTime.of(9, 0)).lastOutTime(LocalTime.of(18, 0))
                    .build();
            when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, DAY))
                    .thenReturn(Optional.of(overridden));

            attendanceService.refreshDailyAttendance(EMP, DAY);

            assertThat(overridden.getStatus()).isEqualTo("ON_DUTY");
            assertThat(overridden.getFirstInTime()).isEqualTo(LocalTime.of(9, 0));
        }

        @Test
        @DisplayName("night shift with outTime on the next morning succeeds and records work hours")
        void nightShiftManualEntrySucceeds() {
            EmpAttendDailySummary existing = EmpAttendDailySummary.builder()
                    .employee(employee).branch(branch).attendDate(DAY)
                    .shift(NIGHT).status("ABSENT").build();
            when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, DAY))
                    .thenReturn(Optional.of(existing));

            attendanceService.recordManualAttendance(ManualAttendanceRequest.builder()
                    .empNo(EMP).attendDate(DAY).status("PRESENT")
                    .inTime(LocalTime.of(22, 0)).outTime(LocalTime.of(6, 0))
                    .remarks("night shift").build());

            assertThat(existing.getFirstInTime()).isEqualTo(LocalTime.of(22, 0));
            assertThat(existing.getLastOutTime()).isEqualTo(LocalTime.of(6, 0));
            assertThat(existing.getTotalWorkHours()).isNotNull();
            // 8 hours minus 60 mins break = 7 hours
            assertThat(existing.getTotalWorkHours().doubleValue()).isEqualTo(7.0);
            assertThat(existing.getIsManualOverride()).isTrue();
        }

        @Test
        @DisplayName("identical in and out time is rejected")
        void identicalInOutTimeIsRejected() {
            assertThatThrownBy(() -> attendanceService.recordManualAttendance(
                    ManualAttendanceRequest.builder()
                            .empNo(EMP).attendDate(DAY).status("PRESENT")
                            .inTime(LocalTime.of(9, 0)).outTime(LocalTime.of(9, 0))
                            .build()))
                    .isInstanceOf(ValidationException.class)
                    .hasMessageContaining("cannot be identical");
        }

        @Test
        @DisplayName("unrostered manual entry dynamically matches shift from inTime")
        void unrosteredManualEntryMatchesShift() {
            when(shiftRosterRepository.findCurrentRosterByEmployee(anyString(), any()))
                    .thenReturn(Optional.empty());
            when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, DAY))
                    .thenReturn(Optional.empty());

            AttendanceSummaryResponse resp = attendanceService.recordManualAttendance(ManualAttendanceRequest.builder()
                    .empNo(EMP).attendDate(DAY).status("PRESENT")
                    .inTime(LocalTime.of(22, 0)).outTime(LocalTime.of(6, 0))
                    .build());

            assertThat(resp.getShiftId()).isEqualTo(2);
            assertThat(resp.getTotalWorkHours()).isEqualTo(new BigDecimal("7.00"));
        }

        @Test
        @DisplayName("inverted daytime times resulting in >16h duration are rejected")
        void excessiveDurationIsRejected() {
            assertThatThrownBy(() -> attendanceService.recordManualAttendance(
                    ManualAttendanceRequest.builder()
                            .empNo(EMP).attendDate(DAY).status("PRESENT")
                            .inTime(LocalTime.of(9, 0)).outTime(LocalTime.of(8, 0))
                            .build()))
                    .isInstanceOf(ValidationException.class)
                    .hasMessageContaining("cannot exceed 16 hours");
        }
    }

    @Nested
    @DisplayName("Assigning a roster row")
    class RosterAssignment {

        @Test
        @DisplayName("an overlapping assignment is refused")
        void overlapIsRefused() {
            when(shiftRepository.findById(1)).thenReturn(Optional.of(GENERAL));
            when(shiftRosterRepository.findActiveRosterByEmployee(EMP)).thenReturn(Optional.empty());
            when(shiftRosterRepository.existsOverlappingRoster(anyString(), any(), any(), any()))
                    .thenReturn(true);

            assertThatThrownBy(() -> attendanceService.assignShiftRoster(ShiftRosterRequest.builder()
                    .empNo(EMP).shiftId(1).branchId(1).effectiveFrom(DAY).build()))
                    .isInstanceOf(ValidationException.class)
                    .hasMessageContaining("overlapping");

            verify(shiftRosterRepository, never()).save(any());
        }

        @Test
        @DisplayName("an assignment starting before the current one is refused, not inverted")
        void backdatedAssignmentIsRefused() {
            when(shiftRepository.findById(2)).thenReturn(Optional.of(NIGHT));
            when(shiftRosterRepository.findActiveRosterByEmployee(EMP)).thenReturn(Optional.of(
                    EmpShiftRoster.builder().rosterId(7).employee(employee).shift(GENERAL)
                            .branch(branch).effectiveFrom(DAY).build()));

            // Closing the open row at (DAY - 5) - 1 would leave effectiveTo before effectiveFrom:
            // a row that can never match any date again.
            assertThatThrownBy(() -> attendanceService.assignShiftRoster(ShiftRosterRequest.builder()
                    .empNo(EMP).shiftId(2).branchId(1).effectiveFrom(DAY.minusDays(5)).build()))
                    .isInstanceOf(ValidationException.class)
                    .hasMessageContaining("must start after");

            verify(shiftRosterRepository, never()).save(any());
        }

        @Test
        @DisplayName("a valid assignment closes the previous row and can be pinned against rotation")
        void validAssignmentClosesAndPins() {
            when(shiftRepository.findById(2)).thenReturn(Optional.of(NIGHT));
            EmpShiftRoster open = EmpShiftRoster.builder().rosterId(7).employee(employee)
                    .shift(GENERAL).branch(branch).effectiveFrom(DAY.minusMonths(1)).build();
            when(shiftRosterRepository.findActiveRosterByEmployee(EMP)).thenReturn(Optional.of(open));
            when(shiftRosterRepository.existsOverlappingRoster(anyString(), any(), any(), any()))
                    .thenReturn(false);
            when(shiftRosterRepository.save(any())).thenAnswer(i -> i.getArgument(0));

            attendanceService.assignShiftRoster(ShiftRosterRequest.builder()
                    .empNo(EMP).shiftId(2).branchId(1).effectiveFrom(DAY).isLocked(true).build());

            assertThat(open.getEffectiveTo()).isEqualTo(DAY.minusDays(1));

            var saved = org.mockito.ArgumentCaptor.forClass(EmpShiftRoster.class);
            verify(shiftRosterRepository, org.mockito.Mockito.atLeast(2)).save(saved.capture());
            EmpShiftRoster created = saved.getAllValues().get(saved.getAllValues().size() - 1);
            assertThat(created.getEffectiveFrom()).isEqualTo(DAY);
            assertThat(created.getIsLocked()).isTrue();
        }
    }

    @Nested
    @DisplayName("The roster decides the shift on every recompute")
    class RosterDrivesTheShift {

        @Test
        @DisplayName("a rotated employee's day is re-measured against the new shift")
        void rotationTakesEffectOnRecompute() {
            // The day was stamped GENERAL; the roster now says NIGHT, as rotation would leave it.
            EmpAttendDailySummary stale = EmpAttendDailySummary.builder()
                    .employee(employee).branch(branch).attendDate(DAY)
                    .shift(GENERAL).status("ABSENT").build();
            when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, DAY))
                    .thenReturn(Optional.of(stale));
            rosterOn(NIGHT);

            attendanceService.refreshDailyAttendance(EMP, DAY);

            assertThat(stale.getShift().getShiftCode()).isEqualTo("NIGHT");
        }

        @Test
        @DisplayName("a day with no roster row keeps the shift it already had")
        void missingRosterDoesNotStripTheShift() {
            EmpAttendDailySummary existing = EmpAttendDailySummary.builder()
                    .employee(employee).branch(branch).attendDate(DAY)
                    .shift(GENERAL).status("PRESENT").build();
            when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, DAY))
                    .thenReturn(Optional.of(existing));
            when(shiftRosterRepository.findCurrentRosterByEmployee(anyString(), any()))
                    .thenReturn(Optional.empty());

            attendanceService.refreshDailyAttendance(EMP, DAY);

            assertThat(existing.getShift()).isNotNull();
            assertThat(existing.getShift().getShiftCode()).isEqualTo("GEN");
        }
    }

    @Nested
    @DisplayName("Does the correction queue actually see these days?")
    class ReachesTheDecideQueue {

        @Test
        @DisplayName("a short night shift is an anomaly, which always flags")
        void shortNightShiftFlags() {
            rosterOn(NIGHT);
            EmpAttendDailySummary s = day(LocalTime.of(22, 0), LocalTime.of(2, 30));
            assertThat(s.getStatus()).isEqualTo("ANOMALY");
            assertThat(s.getRequiresAction()).isTrue();
            assertThat(s.getActionType()).isEqualTo("INSUFFICIENT_HOURS");
        }

        @Test
        @DisplayName("a permission half-day reaches the queue only via the overtime flag")
        void permissionHalfDayReachesTheQueueByOvertime() {
            // Permission 09:00-11:00 pushes the late threshold out to 11:00, so an 11:00 arrival is
            // not late; leaving at 17:45 is exactly grace-out, so it is not early either. Neither
            // LATE_IN nor EARLY_OUT fires.
            // 100 minutes credited: with the 15 forgiven at grace-out the day is still 20 short.
            permissionOf(100, LocalTime.of(9, 0), LocalTime.of(11, 0));
            EmpAttendDailySummary s = day(LocalTime.of(11, 0), LocalTime.of(17, 45));

            assertThat(s.getStatus()).isEqualTo("HALF_DAY");
            assertThat(s.getIsLateEntry()).isFalse();
            assertThat(s.getIsEarlyExit()).isFalse();

            // What actually locks the day is overtime — and only because a HALF_DAY measures overtime
            // against HALF the shift (240 min), so 445 effective minutes report 205 minutes of
            // "overtime" on a day the employee was short. That clears the 60-minute flag threshold,
            // so detectFlags raises OT_ABOVE_THRESHOLD and the day does reach HR.
            assertThat(s.getOvertimeMins()).isEqualTo(205);
            assertThat(s.getOvertimeMins()).isGreaterThanOrEqualTo(60);
        }

        @Test
        @DisplayName("no half-day escapes every flag on a shift with normal grace times")
        void noFlaglessHalfDayOnAGraceConfiguredShift() {
            // To carry no flag a HALF_DAY would need: on time, not early, and overtime under 60 —
            // i.e. effective under 300. But being neither late nor early on GENERAL means spanning at
            // least graceIn 09:15 to graceOut 17:45, which is 450 attended minutes. The two cannot
            // both hold, so every HALF_DAY on this shift trips at least one flag.
            for (int inMin = 0; inMin <= 240; inMin += 15) {
                for (int outMin = 0; outMin <= 240; outMin += 15) {
                    LocalTime in  = LocalTime.of(9, 0).plusMinutes(inMin);
                    LocalTime out = LocalTime.of(14, 0).plusMinutes(outMin);
                    if (!out.isAfter(in)) continue;
                    EmpAttendDailySummary s = day(in, out);
                    if (!"HALF_DAY".equals(s.getStatus())) continue;
                    boolean flagged = Boolean.TRUE.equals(s.getIsLateEntry())
                            || Boolean.TRUE.equals(s.getIsEarlyExit())
                            || (s.getOvertimeMins() != null && s.getOvertimeMins() >= 60);
                    assertThat(flagged)
                            .as("HALF_DAY %s-%s carried no flag and would resolve itself", in, out)
                            .isTrue();
                }
            }
        }

        @Test
        @DisplayName("the same day arriving late does flag")
        void lateArrivalHalfDayFlags() {
            EmpAttendDailySummary s = day(LocalTime.of(11, 0), LocalTime.of(17, 45));
            assertThat(s.getStatus()).isEqualTo("HALF_DAY");
            assertThat(s.getIsLateEntry()).isTrue();
        }
    }
}
