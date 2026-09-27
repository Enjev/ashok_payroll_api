package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.ManualAttendanceRequest;
import com.jeevantech.payroll.dto.request.tams.ManualPunchActionDTO;
import com.jeevantech.payroll.dto.response.tams.AttendanceSummaryResponse;
import com.jeevantech.payroll.dto.response.tams.ManualPunchRequestResponse;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpManualPunchRequest;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpManualPunchRequestRepository;
import com.jeevantech.payroll.service.attendance.impl.ManualPunchApprovalServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A manual punch-in is a request first and attendance only once approved. These pin down that
 * nothing reaches the attendance tables before approval, and that the approver is recorded.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Manual punch approval — nothing becomes attendance until approved")
class ManualPunchApprovalWorkflowTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 20);

    @Mock private EmpManualPunchRequestRepository requestRepository;
    @Mock private EmpMasterRepository empMasterRepository;
    @Mock private EmpAttendDailySummaryRepository dailySummaryRepository;
    @Mock private MasterShiftRepository shiftRepository;
    @Mock private AttendanceService attendanceService;

    @InjectMocks private ManualPunchApprovalServiceImpl service;

    private EmpMaster employee;

    @BeforeEach
    void setUp() {
        employee = new EmpMaster();
        employee.setEmpNo("W001");
        employee.setEmpName("Worker One");

        MasterBranch branch = new MasterBranch();
        branch.setBranchId(1);

        when(empMasterRepository.findById("W001")).thenReturn(Optional.of(employee));
        when(empMasterRepository.findEmpNamesByEmpNoIn(anyCollection()))
                .thenReturn(List.<Object[]>of(new Object[]{"HR01", "Hr Admin"}, new Object[]{"MGR1", "Line Manager"}));
        when(attendanceService.validateManualAttendance(any())).thenReturn("PRESENT");
        when(attendanceService.resolveManualEntryBranch(any(), any())).thenReturn(branch);
        when(requestRepository.save(any(EmpManualPunchRequest.class))).thenAnswer(inv -> {
            EmpManualPunchRequest r = inv.getArgument(0);
            if (r.getId() == null) r.setId(42L);
            return r;
        });
    }

    private ManualAttendanceRequest entry() {
        return ManualAttendanceRequest.builder()
                .empNo("W001").attendDate(DAY).status("present")
                .inTime(LocalTime.of(8, 0)).outTime(LocalTime.of(17, 0))
                .remarks("Biometric not working").build();
    }

    private EmpManualPunchRequest pending() {
        return EmpManualPunchRequest.builder()
                .id(42L).employee(employee).attendDate(DAY).branchId(1)
                .proposedStatus("PRESENT").inTime(LocalTime.of(8, 0)).outTime(LocalTime.of(17, 0))
                .status("PENDING").currentLevel(1).requestedByEmpNo("HR01").build();
    }

    private ManualPunchActionDTO act(String action) {
        return ManualPunchActionDTO.builder().action(action).notes("Verified with supervisor").build();
    }

    @Test
    void creatingARequestDoesNotTouchAttendance() {
        EmpAttendDailySummary day = new EmpAttendDailySummary();
        day.setStatus("ABSENT");
        day.setTotalWorkHours(BigDecimal.ZERO);
        when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate("W001", DAY)).thenReturn(Optional.of(day));

        ManualPunchRequestResponse res = service.createRequest(entry(), "HR01");

        assertThat(res.getStatus()).isEqualTo("PENDING");
        assertThat(res.getProposedStatus()).isEqualTo("PRESENT");
        assertThat(res.getCurrentStatus()).as("before-snapshot of the day").isEqualTo("ABSENT");
        assertThat(res.getRequestedByEmpNo()).isEqualTo("HR01");
        assertThat(res.getRequestedByName()).isEqualTo("Hr Admin");
        verify(attendanceService, never()).recordManualAttendance(any());
    }

    @Test
    void secondPendingRequestForTheSameDayIsRefused() {
        when(requestRepository.existsByEmployee_EmpNoAndAttendDateAndStatus("W001", DAY, "PENDING")).thenReturn(true);

        assertThatThrownBy(() -> service.createRequest(entry(), "HR01"))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("already awaiting approval");
        verify(requestRepository, never()).save(any());
    }

    @Test
    void approvalAppliesTheEntryAndRecordsTheApprover() {
        when(requestRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(pending()));
        when(attendanceService.recordManualAttendance(any()))
                .thenReturn(AttendanceSummaryResponse.builder().summaryId(900L).build());

        ManualPunchRequestResponse res = service.processAction(42L, act("approve"), "MGR1");

        ArgumentCaptor<ManualAttendanceRequest> applied = ArgumentCaptor.forClass(ManualAttendanceRequest.class);
        verify(attendanceService).recordManualAttendance(applied.capture());
        assertThat(applied.getValue().getEmpNo()).isEqualTo("W001");
        assertThat(applied.getValue().getInTime()).isEqualTo(LocalTime.of(8, 0));
        assertThat(applied.getValue().getOutTime()).isEqualTo(LocalTime.of(17, 0));

        assertThat(res.getStatus()).isEqualTo("APPROVED");
        assertThat(res.getApproverEmpNo()).isEqualTo("MGR1");
        assertThat(res.getApproverName()).isEqualTo("Line Manager");
        assertThat(res.getApproverNotes()).isEqualTo("Verified with supervisor");
        assertThat(res.getApprovedAt()).isNotNull();
        assertThat(res.getAppliedSummaryId()).isEqualTo(900L);
    }

    @Test
    void rejectionNeedsAReasonAndNeverApplies() {
        when(requestRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(pending()));

        assertThatThrownBy(() -> service.processAction(42L, act("REJECT"), "MGR1"))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Rejection reason");

        ManualPunchActionDTO reject = act("REJECT");
        reject.setRejectionReason("Worker was on leave");
        ManualPunchRequestResponse res = service.processAction(42L, reject, "MGR1");

        assertThat(res.getStatus()).isEqualTo("REJECTED");
        assertThat(res.getRejectedBy()).isEqualTo("MGR1");
        assertThat(res.getRejectedByName()).isEqualTo("Line Manager");
        assertThat(res.getRejectionReason()).isEqualTo("Worker was on leave");
        verify(attendanceService, never()).recordManualAttendance(any());
    }

    @Test
    void decidedRequestCannotBeActedOnAgain() {
        EmpManualPunchRequest done = pending();
        done.setStatus("APPROVED");
        when(requestRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(done));

        assertThatThrownBy(() -> service.processAction(42L, act("APPROVE"), "MGR1"))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("already been approved");
        verify(attendanceService, never()).recordManualAttendance(any());
    }

    @Test
    void unknownActionIsRefusedRatherThanTreatedAsApprove() {
        assertThatThrownBy(() -> service.processAction(42L, act("MAYBE"), "MGR1"))
                .isInstanceOf(ValidationException.class);
        verify(attendanceService, never()).recordManualAttendance(any());
    }

    @Test
    void requesterCannotApproveTheirOwnRequest() {
        when(requestRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(pending()));

        assertThatThrownBy(() -> service.processAction(42L, act("APPROVE"), "HR01"))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("someone else");
        verify(attendanceService, never()).recordManualAttendance(any());
    }

    @Test
    void selfApprovalAllowedWhenConfigured() {
        ReflectionTestUtils.setField(service, "allowSelfApproval", true);
        when(requestRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(pending()));
        when(attendanceService.recordManualAttendance(any()))
                .thenReturn(AttendanceSummaryResponse.builder().summaryId(900L).build());

        assertThat(service.processAction(42L, act("APPROVE"), "HR01").getStatus()).isEqualTo("APPROVED");
    }

    @Test
    void failureWhileApplyingLeavesTheRequestPending() {
        EmpManualPunchRequest req = pending();
        when(requestRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(req));
        when(attendanceService.recordManualAttendance(any()))
                .thenThrow(new ValidationException("Payroll for September is finalised"));

        assertThatThrownBy(() -> service.processAction(42L, act("APPROVE"), "MGR1"))
                .isInstanceOf(ValidationException.class);
        assertThat(req.getStatus()).isEqualTo("PENDING");
        verify(requestRepository, never()).save(any());
    }

    @Test
    void staleLevelIsRefused() {
        when(requestRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(pending()));
        ManualPunchActionDTO a = act("APPROVE");
        a.setLevel(2);

        assertThatThrownBy(() -> service.processAction(42L, a, "MGR1"))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("level 1");
    }

    @Test
    void onlyTheRequesterCanCancel() {
        when(requestRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(pending()));

        assertThatThrownBy(() -> service.cancelRequest(42L, "MGR1"))
                .isInstanceOf(ValidationException.class);
        assertThat(service.cancelRequest(42L, "HR01").getStatus()).isEqualTo("CANCELLED");
    }
}
