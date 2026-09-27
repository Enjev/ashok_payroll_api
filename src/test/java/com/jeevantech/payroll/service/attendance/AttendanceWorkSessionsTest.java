package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendRawPunch;
import com.jeevantech.payroll.entity.tams.EmpShiftRoster;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * The engine measuring a day by its work sessions: the time between two stints is neither worked
 * hours nor overtime, the day's status is still measured on its whole span, and a half day earns
 * no overtime. Cases are production's, 26 September 2026.
 */
@DisplayName("Attendance engine — a day is the time actually at work")
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AttendanceWorkSessionsTest {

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

    private static final String EMP = "10535";
    private static final LocalDate DAY = LocalDate.of(2026, 9, 26);

    /** From the day before, so every case here is measured by sessions. */
    @Spy private WorkSessionPolicy workSessionPolicy = new WorkSessionPolicy(true, "2026-09-25");

    @InjectMocks private AttendanceService attendanceService;

    /** 09:00–18:00, 60m break, 480 expected. */
    private static final MasterShift GENERAL = MasterShift.builder()
            .shiftId(1).shiftCode("GEN").shiftName("General")
            .startTime(java.time.LocalTime.of(9, 0)).endTime(java.time.LocalTime.of(18, 0)).isNextDay(false)
            .workDurationMins(480).breakDurationMins(60)
            .graceInTime(java.time.LocalTime.of(9, 15)).graceOutTime(java.time.LocalTime.of(17, 45))
            .earlyInMins(120).lateOutMins(360).isActive(true)
            .build();

    private EmpMaster employee;
    private MasterBranch branch;

    @BeforeEach
    void setUp() {
        AttendanceTestWiring.useRealResolvers(punchDirectionResolver, attendanceDayResolver,
                attendanceDeviceRepository, shiftRosterRepository, dailySummaryRepository);
        // One reader typed IN and one typed OUT, as at the Sizing gates.
        when(attendanceDeviceRepository.findAll()).thenReturn(List.of(
                AttendanceDevice.builder().deviceId(1L).esslSerial("IN1").deviceType("IN").build(),
                AttendanceDevice.builder().deviceId(2L).esslSerial("OUT1").deviceType("OUT").build()));

        branch = MasterBranch.builder().branchId(1).build();
        employee = EmpMaster.builder().empNo(EMP).empName("Test").status("ACTIVE").build();
        employee.setJobDetail(EmpJobDetail.builder()
                .employee(employee).branch(branch).weekOffDay("SUNDAY")
                .dateOfJoining(DAY.minusYears(1)).build());

        when(empMasterRepository.findByEmpNoWithJobDetail(EMP)).thenReturn(Optional.of(employee));
        when(holidayRepository.isHoliday(anyInt(), any())).thenReturn(false);
        when(leaveRequestRepository.findApprovedLeaveOnDate(anyString(), any())).thenReturn(Optional.empty());
        when(permissionRepository.findByEmployeeEmpNoAndReqDateAndStatus(anyString(), any(), anyString()))
                .thenReturn(List.of());
        when(dailySummaryRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(shiftRosterRepository.findCurrentRosterByEmployee(anyString(), any()))
                .thenReturn(Optional.of(EmpShiftRoster.builder()
                        .employee(employee).shift(GENERAL).branch(branch)
                        .effectiveFrom(DAY.minusMonths(1)).build()));
    }

    private static EmpAttendRawPunch in(LocalDateTime t)  { return tap(t, "IN1"); }
    private static EmpAttendRawPunch out(LocalDateTime t) { return tap(t, "OUT1"); }

    private static EmpAttendRawPunch tap(LocalDateTime t, String reader) {
        return EmpAttendRawPunch.builder().punchTime(t).deviceId(reader).punchDirection("IN").build();
    }

    /** Runs a day holding these taps through the engine and returns it. */
    private EmpAttendDailySummary measure(LocalDate date, EmpAttendRawPunch... taps) {
        EmpAttendDailySummary summary = EmpAttendDailySummary.builder()
                .summaryId(1L).employee(employee).branch(branch).attendDate(date)
                .punches(new ArrayList<>(List.of(taps))).build();
        when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, date)).thenReturn(Optional.of(summary));
        attendanceService.refreshDailyAttendance(EMP, date);
        return summary;
    }

    private static LocalDateTime at(int plusDays, int h, int m) {
        return DAY.plusDays(plusDays).atTime(h, m);
    }

    @Test
    @DisplayName("two stints: the five-hour gap is not work and not overtime (10535)")
    void theGapBetweenTwoStintsIsNotWork() {
        EmpAttendDailySummary day = measure(DAY,
                in(at(0, 8, 26)), out(at(0, 17, 37)), in(at(0, 22, 31)), out(at(1, 2, 50)));

        // 9h11 + 4h19 = 810 at work, less the 60-minute break = 750; 750 - 480 expected = 270 OT.
        assertThat(day.getSessionCount()).isEqualTo(2);
        assertThat(day.getUnworkedGapMins()).as("22:31 - 17:37").isEqualTo(294);
        assertThat(day.getTotalWorkHours()).isEqualByComparingTo(new BigDecimal("12.50"));
        assertThat(day.getOvertimeMins()).as("was 564 on first-in to last-out").isEqualTo(270);
        assertThat(day.getStatus()).isEqualTo("PRESENT");
        assertThat(day.getFirstInTime()).as("the register keeps the day's first-in").isEqualTo(at(0, 8, 26).toLocalTime());
        assertThat(day.getLastOutTime()).isEqualTo(at(1, 2, 50).toLocalTime());
    }

    @Test
    @DisplayName("a morning stint never punched out, then a night: no overtime from the gap (13176)")
    void anUnclosedStintEarnsNothing() {
        EmpAttendDailySummary day = measure(DAY,
                in(at(0, 5, 44)), in(at(0, 21, 46)), out(at(1, 6, 5)));

        assertThat(day.getSessionCount()).isEqualTo(2);
        assertThat(day.getUnworkedGapMins()).as("the unclosed morning and the gap after it").isEqualTo(962);
        assertThat(day.getOvertimeMins()).as("was 980 on first-in to last-out").isZero();
        assertThat(day.getTotalWorkHours()).as("8h19 at work less the break").isEqualByComparingTo(new BigDecimal("7.32"));
        assertThat(day.getStatus()).as("status is measured on the span and left to the reviewer")
                .isEqualTo("PRESENT");
    }

    @Test
    @DisplayName("a one-stint day is measured exactly as before")
    void aOneStintDayIsUnchanged() {
        EmpAttendDailySummary day = measure(DAY, in(at(0, 8, 55)), out(at(0, 19, 10)));

        // 615 - 60 = 555; 555 - 480 = 75 OT, as it always was.
        assertThat(day.getSessionCount()).isEqualTo(1);
        assertThat(day.getUnworkedGapMins()).isZero();
        assertThat(day.getTotalWorkHours()).isEqualByComparingTo(new BigDecimal("9.25"));
        assertThat(day.getOvertimeMins()).isEqualTo(75);
        assertThat(day.getStatus()).isEqualTo("PRESENT");
    }

    @Test
    @DisplayName("a short step out does not split the day")
    void aLunchStepOutIsOneStint() {
        EmpAttendDailySummary day = measure(DAY,
                in(at(0, 8, 55)), out(at(0, 13, 0)), in(at(0, 13, 40)), out(at(0, 18, 5)));

        assertThat(day.getSessionCount()).isEqualTo(1);
        assertThat(day.getUnworkedGapMins()).isZero();
        assertThat(day.getTotalWorkHours()).isEqualByComparingTo(new BigDecimal("8.17"));
    }

    @Test
    @DisplayName("a half day earns no overtime")
    void aHalfDayEarnsNoOvertime() {
        // 11:00-17:30 = 390 - 60 = 330 attended, ratio 0.69: a half day. Before the cutover the
        // 90 minutes past the half-day line (240) were paid as overtime.
        EmpAttendDailySummary day = measure(DAY, in(at(0, 11, 0)), out(at(0, 17, 30)));

        assertThat(day.getStatus()).isEqualTo("HALF_DAY");
        assertThat(day.getOvertimeMins()).isZero();
    }

    @Test
    @DisplayName("before the cutover a day is measured first-in to last-out, as it was paid")
    void beforeTheCutoverNothingChanges() {
        LocalDate earlier = DAY.minusDays(2);
        EmpAttendDailySummary day = measure(earlier,
                tap(earlier.atTime(8, 26), "IN1"), tap(earlier.atTime(17, 37), "OUT1"),
                tap(earlier.atTime(22, 31), "IN1"), tap(earlier.plusDays(1).atTime(2, 50), "OUT1"));

        assertThat(day.getSessionCount()).isNull();
        assertThat(day.getUnworkedGapMins()).isNull();
        // 1104 - 60 = 1044; 1044 - 480 = 564 — the figure production showed.
        assertThat(day.getOvertimeMins()).isEqualTo(564);
    }

    @Test
    @DisplayName("before the cutover a half day still earns the overtime it was paid")
    void beforeTheCutoverAHalfDayKeepsItsOvertime() {
        LocalDate earlier = DAY.minusDays(2);
        EmpAttendDailySummary day = measure(earlier,
                tap(earlier.atTime(11, 0), "IN1"), tap(earlier.atTime(17, 30), "OUT1"));

        assertThat(day.getStatus()).isEqualTo("HALF_DAY");
        assertThat(day.getOvertimeMins()).isEqualTo(90);
    }
}
