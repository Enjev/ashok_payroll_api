package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendRawPunch;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The correction sync runs once the punch's transaction has committed.
 *
 * <p>It runs in a transaction of its own, and it used to run inside the punch's still-open one,
 * where it could not see the punch just recorded: saving the day failed with "Row was already
 * updated or deleted by another transaction" on every recorded punch, so corrections only ever
 * appeared when the day was reprocessed.
 */
@DisplayName("Corrections are synced after the punch commits")
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AttendanceCorrectionSyncTimingTest {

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

    private static final String EMP = "10535";
    private static final LocalDate DAY = LocalDate.of(2026, 8, 4);

    @BeforeEach
    void setUp() {
        AttendanceTestWiring.useRealResolvers(punchDirectionResolver, attendanceDayResolver,
                attendanceDeviceRepository, shiftRosterRepository, dailySummaryRepository);
        MasterBranch branch = MasterBranch.builder().branchId(1).build();
        EmpMaster employee = EmpMaster.builder().empNo(EMP).empName("Test").status("ACTIVE").build();
        employee.setJobDetail(EmpJobDetail.builder().employee(employee).branch(branch).weekOffDay("SUNDAY")
                .dateOfJoining(DAY.minusYears(1)).build());
        when(empMasterRepository.findByEmpNoWithJobDetail(EMP)).thenReturn(Optional.of(employee));
        when(holidayRepository.isHoliday(anyInt(), any())).thenReturn(false);
        when(leaveRequestRepository.findApprovedLeaveOnDate(anyString(), any())).thenReturn(Optional.empty());
        when(permissionRepository.findByEmployeeEmpNoAndReqDateAndStatus(anyString(), any(), anyString())).thenReturn(List.of());
        when(dailySummaryRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(EMP, DAY)).thenReturn(Optional.of(
                EmpAttendDailySummary.builder().summaryId(25425L).employee(employee).branch(branch).attendDate(DAY)
                        .punches(new ArrayList<>(List.of(
                                EmpAttendRawPunch.builder().punchTime(DAY.atTime(8, 30)).deviceId("R").build(),
                                EmpAttendRawPunch.builder().punchTime(DAY.atTime(12, 0)).deviceId("R").build())))
                        .build()));
    }

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("inside a transaction, the sync waits for the commit and reloads the day by id")
    void insideATransactionTheSyncWaitsForTheCommit() {
        TransactionSynchronizationManager.initSynchronization();

        attendanceService.refreshDailyAttendance(EMP, DAY);

        verify(attendanceDecideService, never()).syncStagingForSummaryId(any());
        verify(attendanceDecideService, never()).syncStagingForSummary(any());

        List<TransactionSynchronization> pending = TransactionSynchronizationManager.getSynchronizations();
        pending.forEach(TransactionSynchronization::afterCommit);

        verify(attendanceDecideService).syncStagingForSummaryId(25425L);
    }

    @Test
    @DisplayName("a rolled-back punch never syncs corrections")
    void aRollbackNeverSyncs() {
        TransactionSynchronizationManager.initSynchronization();

        attendanceService.refreshDailyAttendance(EMP, DAY);
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verify(attendanceDecideService, never()).syncStagingForSummaryId(any());
    }

    @Test
    @DisplayName("outside a transaction it syncs immediately, as before")
    void outsideATransactionItSyncsAtOnce() {
        attendanceService.refreshDailyAttendance(EMP, DAY);

        verify(attendanceDecideService).syncStagingForSummaryId(25425L);
    }
}
