package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.ConfirmPunchRequest;
import com.jeevantech.payroll.dto.response.tams.AttendanceSummaryResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendRawPunch;
import com.jeevantech.payroll.entity.tams.EmpPermission;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AttendanceServiceTest {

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
    @Mock private com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository attendanceDeviceRepository;
    @Mock private PunchDirectionResolver punchDirectionResolver;
    @Mock private AttendanceDayResolver attendanceDayResolver;

    @InjectMocks
    private AttendanceService attendanceService;

    private EmpMaster employee;
    private MasterBranch branch;
    private MasterShift nightShift;
    private EmpShiftRoster nightRoster;

    @BeforeEach
    void setup() {
        AttendanceTestWiring.useRealResolvers(punchDirectionResolver, attendanceDayResolver,
                attendanceDeviceRepository, shiftRosterRepository, dailySummaryRepository);

        employee = EmpMaster.builder()
                .empNo("EMP123")
                .status("ACTIVE") // Fix: required by recordPunch validation
                .build();
        branch = MasterBranch.builder().branchId(1).build();

        EmpJobDetail jobDetail = EmpJobDetail.builder()
                .employee(employee)
                .branch(branch)
                .weekOffDay("SATURDAY,SUNDAY") // Fix 1 setup
                .build();
        employee.setJobDetail(jobDetail);

        nightShift = MasterShift.builder()
                .shiftId(99)
                .shiftCode("NS")
                .startTime(LocalTime.of(22, 0))
                .endTime(LocalTime.of(6, 0))
                .isNextDay(true)
                .graceInTime(LocalTime.of(22, 15))
                .graceOutTime(LocalTime.of(5, 45))
                .workDurationMins(480)
                .lateOutMins(360) // 6 hours
                .earlyInMins(120) // 2 hours
                .build();

        nightRoster = EmpShiftRoster.builder()
                .employee(employee)
                .shift(nightShift)
                .branch(branch)
                .effectiveFrom(LocalDate.of(2000, 1, 1))
                .build();
    }

    @Test
    void testIsWeekOff_WithCommaSeparatedDays() {
        // Bug #5 Fix - Comma Week Offs
        // Scenario: Employee has weekOffDay = "SATURDAY,SUNDAY".
        LocalDate saturday = LocalDate.of(2023, 10, 14); // A known Saturday
        LocalDate sunday = LocalDate.of(2023, 10, 15);   // A known Sunday
        LocalDate monday = LocalDate.of(2023, 10, 16);   // A known Monday

        // Act
        Boolean isSaturdayOff = org.springframework.test.util.ReflectionTestUtils.invokeMethod(
                attendanceService, "isWeekOff", saturday, "SATURDAY,SUNDAY");
        Boolean isSundayOff = org.springframework.test.util.ReflectionTestUtils.invokeMethod(
                attendanceService, "isWeekOff", sunday, "SATURDAY,SUNDAY");
        Boolean isMondayOff = org.springframework.test.util.ReflectionTestUtils.invokeMethod(
                attendanceService, "isWeekOff", monday, "SATURDAY,SUNDAY");

        // Assert
        assertThat(isSaturdayOff).isTrue();
        assertThat(isSundayOff).isTrue();
        assertThat(isMondayOff).isFalse();
    }

    @Test
    void testConfirmPunch_NightShiftLateOut_IsEarlyExitEvaluatedCorrectly() {
        // Bug #2, #3, #4 Fix - Midnight-safe early exit & date alignment
        LocalDate punchDate = LocalDate.of(2023, 10, 10);
        LocalDateTime punchIn = punchDate.atTime(22, 10); // Not late (<= 22:15)
        LocalDateTime punchOut = punchDate.plusDays(1).atTime(5, 30); // Early exit (before 05:45)

        // Setup the summary that ALREADY has the IN punch
        EmpAttendRawPunch inPunch = EmpAttendRawPunch.builder()
                .punchTime(punchIn)
                .punchDirection("IN")
                .build();
        List<EmpAttendRawPunch> existingPunches = new ArrayList<>();
        existingPunches.add(inPunch);

        EmpAttendDailySummary summary = EmpAttendDailySummary.builder()
                .employee(employee)
                .branch(branch)
                .shift(nightShift)
                .attendDate(punchDate)
                .punches(existingPunches)
                .build();

        // 1. ResolvePunchDate mocks (covers yesterday, today, and tomorrow):
        when(shiftRosterRepository.findCurrentRosterByEmployee(eq("EMP123"), any()))
                .thenReturn(Optional.of(nightRoster));
        
        // Find by ID and related entity lookups (use lenient as some may be skipped)
        lenient().when(empMasterRepository.findById("EMP123")).thenReturn(Optional.of(employee));
        lenient().when(branchRepository.findById(1)).thenReturn(Optional.of(branch));
        lenient().when(jobDetailRepository.findByEmployee_EmpNo("EMP123")).thenReturn(Optional.of(employee.getJobDetail()));

        // Return the summary for 10/10 when queried
        lenient().when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate("EMP123", punchDate))
                .thenReturn(Optional.of(summary));

        // Mock saves
        lenient().when(punchRepository.save(any())).thenAnswer(inv -> {
            EmpAttendRawPunch p = inv.getArgument(0);
            summary.getPunches().add(p);
            return p;
        });
        when(dailySummaryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // Act: Confirm OUT punch
        ConfirmPunchRequest request = ConfirmPunchRequest.builder()
                .empNo("EMP123")
                .branchId(1)
                .punchDirection("OUT")
                .punchTime(punchOut)
                .build();
        AttendanceSummaryResponse response = attendanceService.confirmPunch(request);

        // Assert
        ArgumentCaptor<EmpAttendDailySummary> summaryCaptor = ArgumentCaptor.forClass(EmpAttendDailySummary.class);
        verify(dailySummaryRepository, atLeastOnce()).save(summaryCaptor.capture());
        EmpAttendDailySummary savedSummary = summaryCaptor.getValue();

        // Date properly resolved back to yesterday
        assertThat(savedSummary.getAttendDate()).isEqualTo(punchDate);
        
        // The thresholds should have properly calculated late/early
        assertThat(savedSummary.getIsLateEntry()).isFalse(); // 22:10 < 22:15
        assertThat(savedSummary.getIsEarlyExit()).isTrue();  // 05:30 < 05:45
    }

    @Test
    void testConfirmPunch_NightShift_ODFullCoverage() {
        // Bug #5 Fix - OD fullOdCoversShift midnight-safe
        LocalDate date = LocalDate.of(2023, 10, 10);
        
        // Setup summary with no punches, but OD mins
        EmpAttendDailySummary summary = EmpAttendDailySummary.builder()
                .employee(employee)
                .branch(branch)
                .shift(nightShift)
                .attendDate(date)
                .onDutyMins(480)
                .punches(new ArrayList<>()) // No punches
                .build();

        // Mock OD approval overlapping entire night shift (22:00 to 06:00 next day)
        EmpPermission odApproval = EmpPermission.builder()
                .employee(employee)
                .reqType("ON_DUTY")
                .reqDate(date)
                .fromTime(LocalTime.of(22, 0))
                .toTime(LocalTime.of(6, 0))
                .durationMins(480) // Fix: required to avoid NPE in refreshPermissionAndOdFields
                .status("APPROVED")
                .build();

        when(permissionRepository.findByEmployeeEmpNoAndReqDateAndStatus("EMP123", date, "APPROVED"))
                .thenReturn(List.of(odApproval));

        lenient().when(empMasterRepository.findById("EMP123")).thenReturn(Optional.of(employee));
        lenient().when(branchRepository.findById(1)).thenReturn(Optional.of(branch));
        lenient().when(jobDetailRepository.findByEmployee_EmpNo("EMP123")).thenReturn(Optional.of(employee.getJobDetail()));

        // We use an IN punch at 22:00 to trigger the flow (or we can just test updateDailySummary indirectly)
        // Since updateDailySummary is private, let's trigger it via confirmPunch
        LocalDateTime punchIn = date.atTime(22, 0);
        when(shiftRosterRepository.findCurrentRosterByEmployee(eq("EMP123"), any()))
                .thenReturn(Optional.of(nightRoster));
                
        when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate("EMP123", date))
                .thenReturn(Optional.of(summary));
        
        lenient().when(punchRepository.save(any())).thenAnswer(inv -> {
            EmpAttendRawPunch p = inv.getArgument(0);
            summary.getPunches().add(p);
            return p;
        });
        when(dailySummaryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ConfirmPunchRequest request = ConfirmPunchRequest.builder()
                .empNo("EMP123")
                .branchId(1)
                .punchDirection("IN")
                .punchTime(punchIn)
                .build();
                
        // Act
        attendanceService.confirmPunch(request);

        // Assert
        ArgumentCaptor<EmpAttendDailySummary> summaryCaptor = ArgumentCaptor.forClass(EmpAttendDailySummary.class);
        verify(dailySummaryRepository, atLeastOnce()).save(summaryCaptor.capture());
        EmpAttendDailySummary savedSummary = summaryCaptor.getValue();
        
        // Late Entry should be false because the OD covers the shift completely,
        // and even though toTime (06:00) < fromTime (22:00) in LocalTime, the LocalDateTime conversion fixed it.
        assertThat(savedSummary.getIsLateEntry()).isFalse();
    }
}
