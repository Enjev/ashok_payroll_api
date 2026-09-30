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
import com.jeevantech.payroll.service.attendance.OvertimeEligibilityPolicyFixtures.Emp;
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
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * The engine deriving a day from its punches for a Staff member and a Worker. Only the overtime
 * differs: hours, status and the short-day verdict are measured the same for both.
 */
@DisplayName("Attendance engine — only a Worker's working day earns overtime")
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AttendanceOvertimeByCategoryTest {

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

    private static final String STAFF = "11511";
    private static final String WORKER = "10388";
    private static final LocalDate SEPT = LocalDate.of(2026, 9, 24);
    private static final LocalDate AUG = LocalDate.of(2026, 8, 27);

    @Spy private WorkSessionPolicy workSessionPolicy = new WorkSessionPolicy(true, "2026-09-01");
    @Spy private OvertimeEligibilityPolicy overtimeEligibility =
            OvertimeEligibilityPolicyFixtures.fromSeptember(Emp.staff(STAFF), Emp.worker(WORKER));

    @InjectMocks private AttendanceService attendanceService;

    /** 09:00–18:00, 60m break, 480 expected. */
    private static final MasterShift GENERAL = MasterShift.builder()
            .shiftId(1).shiftCode("GEN").shiftName("General")
            .startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(18, 0)).isNextDay(false)
            .workDurationMins(480).breakDurationMins(60)
            .graceInTime(LocalTime.of(9, 15)).graceOutTime(LocalTime.of(17, 45))
            .earlyInMins(120).lateOutMins(360).isActive(true)
            .build();

    private final MasterBranch branch = MasterBranch.builder().branchId(1).build();

    @BeforeEach
    void setUp() {
        AttendanceTestWiring.useRealResolvers(punchDirectionResolver, attendanceDayResolver,
                attendanceDeviceRepository, shiftRosterRepository, dailySummaryRepository);
        when(attendanceDeviceRepository.findAll()).thenReturn(List.of(
                AttendanceDevice.builder().deviceId(1L).esslSerial("IN1").deviceType("IN").build(),
                AttendanceDevice.builder().deviceId(2L).esslSerial("OUT1").deviceType("OUT").build()));
        when(holidayRepository.isHoliday(anyInt(), any())).thenReturn(false);
        when(leaveRequestRepository.findApprovedLeaveOnDate(anyString(), any())).thenReturn(Optional.empty());
        when(permissionRepository.findByEmployeeEmpNoAndReqDateAndStatus(anyString(), any(), anyString()))
                .thenReturn(List.of());
        when(dailySummaryRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(shiftRosterRepository.findCurrentRosterByEmployee(anyString(), any()))
                .thenReturn(Optional.of(EmpShiftRoster.builder().shift(GENERAL).branch(branch)
                        .effectiveFrom(AUG.minusMonths(1)).build()));
    }

    private EmpMaster employee(String empNo) {
        EmpMaster e = EmpMaster.builder().empNo(empNo).empName("Test").status("ACTIVE").build();
        e.setJobDetail(EmpJobDetail.builder().employee(e).branch(branch).weekOffDay("SUNDAY")
                .dateOfJoining(AUG.minusYears(1)).build());
        when(empMasterRepository.findByEmpNoWithJobDetail(empNo)).thenReturn(Optional.of(e));
        return e;
    }

    private static EmpAttendRawPunch tap(LocalDate date, int h, int m, String reader) {
        return EmpAttendRawPunch.builder().punchTime(date.atTime(h, m)).deviceId(reader).punchDirection("IN").build();
    }

    /** 08:55 in, the given out: 615 minutes to 19:10, less the break, is 555 — 75 over the shift. */
    private EmpAttendDailySummary measure(String empNo, LocalDate date, int outH, int outM) {
        return measure(empNo, date, 8, 55, outH, outM);
    }

    private EmpAttendDailySummary measure(String empNo, LocalDate date, int inH, int inM, int outH, int outM) {
        EmpAttendDailySummary summary = EmpAttendDailySummary.builder()
                .summaryId(1L).employee(employee(empNo)).branch(branch).attendDate(date)
                .punches(new ArrayList<>(List.of(tap(date, inH, inM, "IN1"), tap(date, outH, outM, "OUT1"))))
                .build();
        when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(empNo, date)).thenReturn(Optional.of(summary));
        attendanceService.refreshDailyAttendance(empNo, date);
        return summary;
    }

    @Test
    @DisplayName("a Staff member's long day is measured in full and carries no overtime")
    void staffEarnNoOvertime() {
        EmpAttendDailySummary day = measure(STAFF, SEPT, 19, 10);

        assertThat(day.getStatus()).isEqualTo("PRESENT");
        assertThat(day.getTotalWorkHours()).as("hours are still recorded").isEqualByComparingTo(new BigDecimal("9.25"));
        assertThat(day.getOvertimeMins()).isZero();
    }

    @Test
    @DisplayName("a Worker's same day still earns its 75 minutes")
    void workersStillEarnOvertime() {
        EmpAttendDailySummary day = measure(WORKER, SEPT, 19, 10);

        assertThat(day.getOvertimeMins()).isEqualTo(75);
    }

    @Test
    @DisplayName("a Staff day in August keeps the overtime it was paid with")
    void augustIsUntouched() {
        EmpAttendDailySummary day = measure(STAFF, AUG, 19, 10);

        assertThat(day.getOvertimeMins()).isEqualTo(75);
    }

    @Test
    @DisplayName("a Staff member's short day is still a half day, so it is still flagged")
    void aShortStaffDayIsStillShort() {
        // 11:00-17:30 = 390 - 60 = 330 attended against 480 expected.
        EmpAttendDailySummary day = measure(STAFF, SEPT, 11, 0, 17, 30);

        assertThat(day.getStatus()).isEqualTo("HALF_DAY");
        assertThat(day.getOvertimeMins()).isZero();
    }
}
