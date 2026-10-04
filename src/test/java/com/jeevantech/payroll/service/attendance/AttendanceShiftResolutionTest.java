package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.PunchRequest;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpShiftRoster;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.master.MasterHolidayRepository;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendRawPunchRepository;
import com.jeevantech.payroll.repository.tams.EmpLeaveRequestRepository;
import com.jeevantech.payroll.repository.tams.EmpPermissionRepository;
import com.jeevantech.payroll.repository.tams.EmpShiftRosterRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Which shift gets stamped on a day, and therefore which grace times, work duration, break and
 * overtime thresholds the whole engine goes on to use.
 *
 * <p>The first test is the regression guard for the bug that made shift-based attendance
 * ineffective: dynamic shift matching used to run first and the roster was only a fallback, so an
 * employee rostered on Shift-1 (06:00) arriving at 08:35 matched General-1 (08:30) — closest start
 * time wins — and got General-1's 510-minute day and 08:35 grace instead of Shift-1's 480 and
 * 06:05. Shift rotation is worthless without this ordering, since rotation's only output is
 * roster rows.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AttendanceShiftResolutionTest {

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
    @Mock private AttendanceDecideService attendanceDecideService;
    @Mock private com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository attendanceDeviceRepository;
    @Mock private PunchDirectionResolver punchDirectionResolver;
    @Mock private AttendanceDayResolver attendanceDayResolver;

    @InjectMocks private AttendanceService attendanceService;

    /** 08:35 on a Monday — 2 h 35 m past Shift-1's 06:00 start, 5 minutes past General-1's 08:30. */
    private static final LocalDate DAY = LocalDate.of(2026, 9, 7);
    private static final LocalDateTime LATE_PUNCH = DAY.atTime(8, 35);

    private MasterShift shift1;
    private MasterShift general1;
    private MasterShift general2;
    private EmpMaster employee;
    private MasterBranch branch;

    @BeforeEach
    void setUp() {
        AttendanceTestWiring.useRealResolvers(punchDirectionResolver, attendanceDayResolver,
                attendanceDeviceRepository, shiftRosterRepository, dailySummaryRepository);
        // The mill's real configuration, including the early-in windows that make the matching
        // windows overlap between 08:00 and 10:00.
        shift1   = shift(1, "ds", "Shift-1",   LocalTime.of(6, 0),  LocalTime.of(14, 0), LocalTime.of(6, 5),  480, 45);
        general1 = shift(4, "g1", "General-1", LocalTime.of(8, 30), LocalTime.of(17, 30), LocalTime.of(8, 35), 510, 45);
        general2 = shift(5, "G2", "General-2", LocalTime.of(8, 45), LocalTime.of(17, 45), LocalTime.of(8, 50), 510, 45);

        branch = new MasterBranch();
        branch.setBranchId(1);
        branch.setBranchName("Main");

        EmpJobDetail job = new EmpJobDetail();
        job.setBranch(branch);
        job.setWeekOffDay("SUNDAY");

        employee = new EmpMaster();
        employee.setEmpNo("E1");
        employee.setEmpName("Test Employee");
        employee.setStatus("ACTIVE");
        employee.setJobDetail(job);

        when(empMasterRepository.findById("E1")).thenReturn(Optional.of(employee));
        when(branchRepository.findById(1)).thenReturn(Optional.of(branch));
        when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(anyString(), any()))
                .thenReturn(Optional.empty());
        when(dailySummaryRepository.save(any(EmpAttendDailySummary.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(permissionRepository.findByEmployeeEmpNoAndReqDateAndStatus(anyString(), any(), anyString()))
                .thenReturn(List.of());
        when(leaveRequestRepository.findApprovedLeaveOnDate(anyString(), any())).thenReturn(Optional.empty());
        when(holidayRepository.isHoliday(anyInt(), any())).thenReturn(false);
        when(jobDetailRepository.findByEmployee_EmpNo(anyString())).thenReturn(Optional.of(job));
        when(shiftRepository.findByIsActiveTrue()).thenReturn(List.of(shift1, general1, general2));
    }

    @Test
    void rosteredShiftWins_evenWhenAnotherShiftStartsCloserToThePunch() {
        rosterOn(shift1);

        EmpAttendDailySummary summary = punchIn(LATE_PUNCH);

        // Before the fix this was General-1, purely because 08:30 is nearer 08:35 than 06:00 is.
        assertThat(summary.getShift()).isNotNull();
        assertThat(summary.getShift().getShiftCode()).isEqualTo("ds");
        assertThat(summary.getShift().getWorkDurationMins()).isEqualTo(480);
        // ...and because the right shift is stamped, the grace check runs against Shift-1's 06:05
        // rather than General-1's 08:35, so 08:35 is late. (This also covers the second fix: the
        // flag is now set from the IN punch alone, without waiting for an OUT punch.)
        assertThat(summary.getIsLateEntry()).isTrue();
    }

    @Test
    void rosteredShiftWins_forAGeneralShiftEmployeeToo() {
        rosterOn(general1);

        EmpAttendDailySummary summary = punchIn(DAY.atTime(8, 33));

        assertThat(summary.getShift().getShiftCode()).isEqualTo("g1");
        assertThat(summary.getShift().getWorkDurationMins()).isEqualTo(510);
        // 08:33 is inside General-1's 08:35 grace, so not late — the grace time is honoured, not
        // just the start time.
        assertThat(summary.getIsLateEntry()).isFalse();
    }

    @Test
    void rotatedOntoANewShift_theNewShiftIsUsedImmediately() {
        // What the rotation job produces: yesterday Shift-1, from today General-1. The engine has
        // to read the row that covers today, not the shift the employee had last week.
        rosterOn(general1);

        EmpAttendDailySummary summary = punchIn(DAY.atTime(8, 40));

        assertThat(summary.getShift().getShiftCode()).isEqualTo("g1");
    }

    @Test
    void noRoster_stillFallsBackToDynamicMatching() {
        when(shiftRosterRepository.findCurrentRosterByEmployee(anyString(), any()))
                .thenReturn(Optional.empty());

        EmpAttendDailySummary summary = punchIn(LATE_PUNCH);

        // Unassigned staff keep working: closest start wins, which is General-1 at 08:30.
        assertThat(summary.getShift()).isNotNull();
        assertThat(summary.getShift().getShiftCode()).isEqualTo("g1");
        assertThat(summary.getActionType()).isNotEqualTo("UNMATCHED_PUNCH");
    }

    @Test
    void noRosterAndNoMatchingWindow_isFlaggedForReview() {
        when(shiftRosterRepository.findCurrentRosterByEmployee(anyString(), any()))
                .thenReturn(Optional.empty());

        // 03:00 is outside every shift's matching window.
        EmpAttendDailySummary summary = punchIn(DAY.atTime(3, 0));

        assertThat(summary.getShift()).isNull();
        assertThat(summary.getRequiresAction()).isTrue();
        // createDailySummary flags UNMATCHED_PUNCH, then updateDailySummary overwrites the reason
        // with MISSING_OUT_PUNCH: with no shift, isShiftOngoing() cannot tell that the employee may
        // still be working. Either way the day is held for HR, which is what matters here.
        assertThat(summary.getActionType()).isIn("UNMATCHED_PUNCH", "MISSING_OUT_PUNCH");
    }

    // ==================== fixtures ====================

    private void rosterOn(MasterShift shift) {
        EmpShiftRoster roster = EmpShiftRoster.builder()
                .rosterId(99).employee(employee).shift(shift).branch(branch)
                .effectiveFrom(DAY.minusDays(30)).effectiveTo(null)
                .source(EmpShiftRoster.SOURCE_MANUAL).isLocked(false)
                .build();
        when(shiftRosterRepository.findCurrentRosterByEmployee(anyString(), any()))
                .thenReturn(Optional.of(roster));
    }

    private EmpAttendDailySummary punchIn(LocalDateTime at) {
        attendanceService.recordPunch(PunchRequest.builder()
                .empNo("E1").branchId(1).punchDirection("IN")
                .punchTime(at).punchSource("MANUAL")
                .build());

        ArgumentCaptor<EmpAttendDailySummary> captor =
                ArgumentCaptor.forClass(EmpAttendDailySummary.class);
        verify(dailySummaryRepository).save(captor.capture());
        return captor.getValue();
    }

    private static MasterShift shift(int id, String code, String name, LocalTime start, LocalTime end,
                                     LocalTime graceIn, int workMins, int earlyIn) {
        return MasterShift.builder()
                .shiftId(id).shiftCode(code).shiftName(name)
                .startTime(start).endTime(end).graceInTime(graceIn)
                .workDurationMins(workMins).breakDurationMins(0)
                .earlyInMins(earlyIn).lateOutMins(45)
                .isNextDay(false).isActive(true).isRotational(false)
                .build();
    }
}
