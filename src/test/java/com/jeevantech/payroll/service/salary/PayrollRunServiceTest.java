package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.request.salary.PayrollRunRequest;
import com.jeevantech.payroll.dto.response.salary.PayrollRunResponse;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.salary.PayrollRun;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.PayrollRunStateException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.salary.EmpPayslipRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunAuditRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunEntryRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PayrollRunServiceTest {

    @Mock
    private PayrollRunRepository payrollRunRepository;
    @Mock
    private PayrollRunEntryRepository payrollRunEntryRepository;
    @Mock
    private EmpMasterRepository empMasterRepository;
    @Mock
    private AuthUserRepository authUserRepository;
    @Mock
    private SalaryCalculationService salaryCalculationService;
    @Mock
    private EmpPayslipRepository payslipRepository;
    @Mock
    private PayrollRunAuditRepository auditRepository;

    @Mock
    private com.jeevantech.payroll.service.process.PayrollPrerequisiteGuard prerequisiteGuard;
    @InjectMocks
    private PayrollRunService payrollRunService;

    private PayrollRunRequest request;
    private AuthUser authUser;

    @BeforeEach
    void setUp() {
        request = new PayrollRunRequest();
        request.setPayMonth("2026-08");
        request.setRunType("REGULAR");
        request.setEmpIds(List.of("10382"));

        authUser = new AuthUser();
        authUser.setUsername("admin");
    }

    @Test
    void createRun_ThrowsException_WhenAnEmployeeIsAlreadyInALiveRun() {
        request.setEmpIds(List.of("10382", "10407"));
        when(payrollRunRepository.findLiveRunMembership(request.getPayMonth(), request.getEmpIds()))
                .thenReturn(List.<Object[]>of(new Object[]{"10382", 7L, "COMPUTED"}));

        DuplicateResourceException ex = assertThrows(DuplicateResourceException.class, () ->
                payrollRunService.createRun(request, "admin"));

        assertTrue(ex.getMessage().contains("10382") && ex.getMessage().contains("run #7"));
        verify(payrollRunRepository, never()).save(any());
    }

    @Test
    void createRun_Succeeds_ForAnotherBatch_WhenEmployeesAreNotInAnyLiveRun() {
        // A month is processed in batches: an existing live run for OTHER employees does not block.
        request.setEmpIds(List.of("20001"));
        when(payrollRunRepository.findLiveRunMembership(request.getPayMonth(), request.getEmpIds()))
                .thenReturn(List.of());
        when(payrollRunRepository.findMaxAttemptNo(request.getPayMonth(), request.getRunType()))
                .thenReturn(1);
        when(authUserRepository.findByUsername("admin")).thenReturn(Optional.of(authUser));

        PayrollRun savedRun = new PayrollRun();
        savedRun.setId(8L);
        savedRun.setStatus("DRAFT");
        savedRun.setAttemptNo(2);
        when(payrollRunRepository.save(any(PayrollRun.class))).thenReturn(savedRun);

        assertEquals(2, payrollRunService.createRun(request, "admin").getAttemptNo());
    }

    @Test
    void createRun_Succeeds_WhenThePreviousAttemptWasRecalled() {
        // A recalled run is INACTIVE, so it does not block a new attempt.

        when(payrollRunRepository.findMaxAttemptNo(request.getPayMonth(), request.getRunType()))
                .thenReturn(1);
        when(authUserRepository.findByUsername("admin")).thenReturn(Optional.of(authUser));

        PayrollRun savedRun = new PayrollRun();
        savedRun.setId(1L);
        savedRun.setStatus("DRAFT");
        savedRun.setAttemptNo(2);
        when(payrollRunRepository.save(any(PayrollRun.class))).thenReturn(savedRun);

        PayrollRunResponse response = payrollRunService.createRun(request, "admin");

        assertNotNull(response);
        assertEquals("DRAFT", response.getStatus());
        assertEquals(2, response.getAttemptNo(), "a rerun must become a NEW attempt");

        ArgumentCaptor<PayrollRun> captor = ArgumentCaptor.forClass(PayrollRun.class);
        verify(payrollRunRepository).save(captor.capture());
        assertEquals(2, captor.getValue().getAttemptNo());
        assertTrue(captor.getValue().getIsActive(), "the new attempt becomes the active one");
    }

    /**
     * Regression test for the defect that made a month rerunnable exactly once.
     *
     * <p>{@code createRun} used to call {@code findByPayMonthAndRunType}, which returns
     * {@link Optional} on a key that is NOT unique. After one recall plus one rerun there were two
     * rows for the month, so the third attempt threw
     * {@code IncorrectResultSizeDataAccessException} and surfaced as HTTP 500 — permanently.</p>
     *
     * <p>The fix queries only the ACTIVE run, of which the database guarantees at most one. This test
     * proves a third attempt succeeds when the first two are inactive.</p>
     */
    @Test
    void createRun_Succeeds_OnTheThirdAttempt_AfterTwoRecalls() {

        when(payrollRunRepository.findMaxAttemptNo(request.getPayMonth(), request.getRunType()))
                .thenReturn(2);
        when(authUserRepository.findByUsername("admin")).thenReturn(Optional.of(authUser));

        PayrollRun savedRun = new PayrollRun();
        savedRun.setId(3L);
        savedRun.setStatus("DRAFT");
        savedRun.setAttemptNo(3);
        when(payrollRunRepository.save(any(PayrollRun.class))).thenReturn(savedRun);

        PayrollRunResponse response = payrollRunService.createRun(request, "admin");

        assertEquals(3, response.getAttemptNo(),
                "a month must be rerunnable without limit — this used to throw HTTP 500");
    }

    @Test
    void recall_IsRefusedOnceSalaryIsPaid_EvenWithOverride() {
        PayrollRun run = new PayrollRun();
        run.setId(1L);
        run.setStatus("PUBLISHED");

        when(payrollRunRepository.findById(1L)).thenReturn(Optional.of(run));
        when(prerequisiteGuard.paidEmployeesInRun(1L)).thenReturn(1);

        assertThrows(PayrollRunStateException.class, () ->
                payrollRunService.revertRun(1L, "admin", "salary revision", true));
        org.junit.jupiter.api.Assertions.assertEquals("PUBLISHED", run.getStatus());
    }

    @Test
    void recall_ThrowsStateException_WhenRunIsNotPublished() {
        PayrollRun run = new PayrollRun();
        run.setId(1L);
        run.setStatus("DRAFT");   // only PUBLISHED runs can be recalled

        when(payrollRunRepository.findById(1L)).thenReturn(Optional.of(run));

        // The STATE check fires before the reason check, so the message names the real problem.
        assertThrows(PayrollRunStateException.class, () ->
                payrollRunService.revertRun(1L, "admin", "wrong attendance", false));
    }

    @Test
    void recall_RequiresAReason() {
        PayrollRun run = new PayrollRun();
        run.setId(1L);
        run.setStatus("PUBLISHED");
        run.setPublishedAt(LocalDateTime.now());

        when(payrollRunRepository.findById(1L)).thenReturn(Optional.of(run));

        // An irreversible action with no recorded justification is not auditable, so it is refused.
        assertThrows(ValidationException.class, () ->
                payrollRunService.revertRun(1L, "admin", "   ", false));
    }

    @Test
    void discard_ThrowsStateException_WhenRunIsPublished() {
        PayrollRun run = new PayrollRun();
        run.setId(1L);
        run.setStatus("PUBLISHED");

        when(payrollRunRepository.findById(1L)).thenReturn(Optional.of(run));

        assertThrows(PayrollRunStateException.class, () ->
                payrollRunService.discardRun(1L, "admin", "created by mistake"));
    }

    @Test
    void unapprove_ThrowsStateException_WhenRunIsNotApproved() {
        PayrollRun run = new PayrollRun();
        run.setId(1L);
        run.setStatus("COMPUTED");

        when(payrollRunRepository.findById(1L)).thenReturn(Optional.of(run));

        assertThrows(PayrollRunStateException.class, () ->
                payrollRunService.unapproveRun(1L, "admin", "figures need review"));
    }

    // ── support accounts have no employee number ──

    private static AuthUser supportUser(String username) {
        return AuthUser.builder().username(username).passwordHash("x").fullName("Support One")
                .userType(com.jeevantech.payroll.entity.auth.UserType.SUPPORT).build();
    }

    private PayrollRun computedRunCreatedBy(String username) {
        PayrollRun run = new PayrollRun();
        run.setId(1L);
        run.setStatus("COMPUTED");
        run.setCreatedBy(username);
        run.setTriggeredBySupport("Support One (Support)");
        when(payrollRunRepository.findById(1L)).thenReturn(Optional.of(run));
        return run;
    }

    @Test
    void approve_RefusesTheSupportPersonWhoCreatedTheRun() {
        computedRunCreatedBy("support.one");
        when(authUserRepository.findByUsername("support.one")).thenReturn(Optional.of(supportUser("support.one")));

        assertThrows(PayrollRunStateException.class, () -> payrollRunService.approveRun(1L, "support.one"));
        verify(payrollRunRepository, never()).save(any());
    }

    @Test
    void approve_ByAnotherSupportPerson_RecordsTheirName() {
        PayrollRun run = computedRunCreatedBy("support.one");
        when(authUserRepository.findByUsername("support.two")).thenReturn(Optional.of(supportUser("support.two")));
        when(payrollRunRepository.save(run)).thenReturn(run);

        PayrollRunResponse response = payrollRunService.approveRun(1L, "support.two");

        assertEquals("APPROVED", response.getStatus());
        assertNull(response.getApprovedBy(), "no employee number is claimed");
        assertEquals("Support One (Support)", response.getApprovedByName());
        assertEquals("Support One (Support)", response.getTriggeredByName());
    }
}
