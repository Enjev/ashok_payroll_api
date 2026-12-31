package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.WorkerPromotionActionDTO;
import com.jeevantech.payroll.dto.request.employee.WorkerPromotionRequestDTO;
import com.jeevantech.payroll.entity.master.MasterWorkGrade;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.employee.EmpWorkerGradePromotion;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMachineAssignmentRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpPerformanceLogRepository;
import com.jeevantech.payroll.repository.employee.EmpReportingManagerRepository;
import com.jeevantech.payroll.repository.employee.EmpWorkGradeAssignmentRepository;
import com.jeevantech.payroll.repository.employee.EmpWorkerGradePromotionRepository;
import com.jeevantech.payroll.repository.master.MasterMachineRepository;
import com.jeevantech.payroll.repository.master.MasterWorkGradeRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.service.employee.impl.WorkerGradePromotionServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.security.access.AccessDeniedException;

/**
 * The promotion workflow is four sequential sign-offs: Supervisor, Head of the Department,
 * General Manager, Managing Director.
 *
 * Before these tests existed, nothing checked the level a reviewer was acting at against the
 * level the request had actually reached. A reviewer signing off from the HOD column on a
 * request still awaiting its supervisor was recorded AS the supervisor, with their remarks
 * stored in supervisor_notes — losing the supervisor's own justification and advancing the
 * request past a level nobody had signed.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Worker promotion — sequential sign-off cannot be skipped or misfiled")
class WorkerPromotionWorkflowTest {

    @Mock private EmpWorkerGradePromotionRepository promotionRepository;
    @Mock private EmpMasterRepository empMasterRepository;
    @Mock private MasterWorkGradeRepository masterWorkGradeRepository;
    @Mock private EmpWorkGradeAssignmentRepository gradeAssignmentRepository;
    @Mock private EmpAttendDailySummaryRepository attendDailySummaryRepository;
    @Mock private EmpMachineAssignmentRepository machineAssignmentRepository;
    @Mock private MasterMachineRepository machineRepository;
    @Mock private EmpReportingManagerRepository reportingManagerRepository;
    @Mock private EmpPerformanceLogRepository performanceLogRepository;
    @Mock private TaskPerformanceService taskPerformanceService;

    @InjectMocks private WorkerGradePromotionServiceImpl service;

    private EmpWorkerGradePromotion requestAt(int level, String status) {
        EmpMaster emp = new EmpMaster();
        emp.setEmpNo("W001");
        emp.setEmpName("Test Worker");

        EmpWorkerGradePromotion p = new EmpWorkerGradePromotion();
        p.setId(77L);
        p.setEmployee(emp);
        p.setRequestDate(LocalDate.now());
        p.setCurrentLevel(level);
        p.setStatus(status);

        when(promotionRepository.findById(77L)).thenReturn(Optional.of(p));
        when(promotionRepository.save(any(EmpWorkerGradePromotion.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(empMasterRepository.findEmpNamesByEmpNoIn(anyCollection()))
                .thenReturn(Collections.emptyList());
        return p;
    }

    private WorkerPromotionActionDTO approveAt(Integer level, String notes) {
        WorkerPromotionActionDTO dto = new WorkerPromotionActionDTO();
        dto.setAction("APPROVE");
        dto.setNotes(notes);
        dto.setLevel(level);
        return dto;
    }

    private WorkerPromotionActionDTO rejectAt(Integer level, String reason) {
        WorkerPromotionActionDTO dto = new WorkerPromotionActionDTO();
        dto.setAction("REJECT");
        dto.setLevel(level);
        dto.setRejectionReason(reason);
        return dto;
    }

    @Test
    @DisplayName("HOD cannot sign off a request still awaiting the supervisor")
    void hodCannotActWhileSupervisorPending() {
        requestAt(1, "PENDING_SUPERVISOR");

        assertThatThrownBy(() ->
                service.processApproval(77L, approveAt(2, "HOD says fine"), "HOD01", Set.of("WORKER_PROMOTION:APPROVE")))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Supervisor sign-off")
                .hasMessageContaining("cannot be");
    }

    @Test
    @DisplayName("MD cannot skip straight to final approval from level 2")
    void mdCannotSkipToFinalApproval() {
        requestAt(2, "PENDING_MANAGER");

        assertThatThrownBy(() ->
                service.processApproval(77L, approveAt(4, "MD approves"), "MD01", Set.of("WORKER_PROMOTION:APPROVE_HOD")))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Head of the Department");
    }

    @Test
    @DisplayName("Supervisor's remarks are filed as the supervisor's and survive the HOD's sign-off")
    void eachLevelKeepsItsOwnRemarks() {
        EmpWorkerGradePromotion p = requestAt(1, "PENDING_SUPERVISOR");

        // L1 signs
        service.processApproval(77L, approveAt(1, "Supervisor: consistent output"), "SUP01", Set.of("WORKER_PROMOTION:APPROVE"));
        assertThat(p.getSupervisorNotes()).isEqualTo("Supervisor: consistent output");
        assertThat(p.getSupervisorEmpNo()).isEqualTo("SUP01");
        assertThat(p.getCurrentLevel()).isEqualTo(2);
        assertThat(p.getStatus()).isEqualTo("PENDING_MANAGER");

        // L2 signs — must not overwrite L1's remarks
        service.processApproval(77L, approveAt(2, "HOD: endorsed"), "HOD01", Set.of("WORKER_PROMOTION:APPROVE_HOD"));
        assertThat(p.getSupervisorNotes())
                .as("the supervisor's justification must survive the HOD's sign-off")
                .isEqualTo("Supervisor: consistent output");
        assertThat(p.getManagerNotes()).isEqualTo("HOD: endorsed");
        assertThat(p.getManagerEmpNo()).isEqualTo("HOD01");
        assertThat(p.getCurrentLevel()).isEqualTo(3);
        assertThat(p.getStatus()).isEqualTo("PENDING_GM");
    }

    @Test
    @DisplayName("A request advances exactly one level per sign-off")
    void advancesOneLevelAtATime() {
        EmpWorkerGradePromotion p = requestAt(2, "PENDING_MANAGER");

        service.processApproval(77L, approveAt(2, "HOD ok"), "HOD01", Set.of("WORKER_PROMOTION:APPROVE_HOD"));

        assertThat(p.getCurrentLevel()).isEqualTo(3);
        assertThat(p.getStatus()).isEqualTo("PENDING_GM");
        assertThat(p.getGmNotes()).as("GM has not acted yet").isNull();
        assertThat(p.getMdNotes()).as("MD has not acted yet").isNull();
    }

    @Test
    @DisplayName("Rejecting at L4 records level 4, not the last level that signed off")
    void rejectionRecordsTheRejectingLevel() {
        EmpWorkerGradePromotion p = requestAt(4, "PENDING_MD");
        // The GM's approval is the last ...ActionAt on the record. Inferring the rejecting level
        // from the timestamps would therefore report L3 — this is the bug the column fixes.
        p.setGmEmpNo("GM01");
        p.setGmActionAt(LocalDateTime.now().minusDays(1));

        service.processApproval(77L, rejectAt(4, "Wage band not approved this cycle"), "MD01", Set.of("WORKER_PROMOTION:APPROVE_MD"));

        assertThat(p.getStatus()).isEqualTo("REJECTED");
        assertThat(p.getRejectedAtLevel())
                .as("the MD rejected at L4, so L4 is what must be recorded")
                .isEqualTo(4);
        assertThat(p.getMdActionAt())
                .as("a rejection is not a sign-off, so the MD's action_at stays null")
                .isNull();
        assertThat(p.getCurrentLevel())
                .as("rejecting must not advance the level — rejected_at_level relies on this")
                .isEqualTo(4);
    }

    @Test
    @DisplayName("Rejecting at an earlier level records that level")
    void rejectionAtSupervisorRecordsLevelOne() {
        EmpWorkerGradePromotion p = requestAt(1, "PENDING_SUPERVISOR");

        service.processApproval(77L, rejectAt(1, "Attendance below threshold"), "SUP01", Set.of("WORKER_PROMOTION:APPROVE"));

        assertThat(p.getRejectedAtLevel()).isEqualTo(1);
        assertThat(p.getSupervisorActionAt()).isNull();
    }

    @Test
    @DisplayName("Raising a request is the supervisor's sign-off — it opens at the HOD, not back at L1")
    void creationCountsAsTheSupervisorSignoff() {
        EmpMaster emp = new EmpMaster();
        emp.setEmpNo("W002");
        emp.setEmpName("New Candidate");

        MasterWorkGrade proposed = new MasterWorkGrade();
        proposed.setWorkGradeId(9);
        proposed.setGrade("SP-VX-G2");

        when(empMasterRepository.findById("W002")).thenReturn(Optional.of(emp));
        when(masterWorkGradeRepository.findById(9)).thenReturn(Optional.of(proposed));
        when(promotionRepository.findFirstByEmployee_EmpNoAndStatusIn(any(), any()))
                .thenReturn(Optional.empty());
        when(gradeAssignmentRepository.findByEmployeeEmpNo("W002")).thenReturn(Optional.empty());
        when(attendDailySummaryRepository.findByEmployeeAndDateRange(any(), any(), any()))
                .thenReturn(Collections.emptyList());
        when(machineAssignmentRepository.findByEmpNoAndDateRange(any(), any(), any()))
                .thenReturn(Collections.emptyList());
        when(machineRepository.findAllById(any())).thenReturn(Collections.emptyList());
        when(reportingManagerRepository.findByEmpNoOrderByPriorityAsc(any()))
                .thenReturn(Collections.emptyList());
        when(empMasterRepository.findEmpNamesByEmpNoIn(anyCollection()))
                .thenReturn(Collections.emptyList());
        Page<com.jeevantech.payroll.entity.employee.EmpPerformanceLog> emptyLogs =
                new PageImpl<>(Collections.emptyList());
        when(performanceLogRepository.findByEmployeeEmpNo(any(), any())).thenReturn(emptyLogs);
        when(promotionRepository.save(any(EmpWorkerGradePromotion.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        WorkerPromotionRequestDTO req = new WorkerPromotionRequestDTO();
        req.setEmpNo("W002");
        req.setProposedGradeId(9);
        req.setProposedSkill("Skilled");
        req.setIncrementSalary(BigDecimal.TEN);
        req.setSupervisorNotes("Supervisor: ready for the next grade");

        service.createPromotionRequest(req, "SUP01");

        ArgumentCaptor<EmpWorkerGradePromotion> saved =
                ArgumentCaptor.forClass(EmpWorkerGradePromotion.class);
        org.mockito.Mockito.verify(promotionRepository).save(saved.capture());
        EmpWorkerGradePromotion p = saved.getValue();

        assertThat(p.getSupervisorEmpNo())
                .as("the creator IS the supervisor")
                .isEqualTo("SUP01");
        assertThat(p.getSupervisorNotes()).isEqualTo("Supervisor: ready for the next grade");
        assertThat(p.getSupervisorActionAt()).isNotNull();
        assertThat(p.getCurrentLevel())
                .as("it must not ask the supervisor to sign off what they just raised")
                .isEqualTo(2);
        assertThat(p.getStatus()).isEqualTo("PENDING_MANAGER");
    }

    @Test
    @DisplayName("A signer without the stage's permission is refused before any state changes")
    void signerWithoutStageAuthorityIsRefused() {
        EmpWorkerGradePromotion p = requestAt(2, "PENDING_MANAGER");

        // Holds only the L1 (supervisor) authority while the request awaits the HOD.
        assertThatThrownBy(() ->
                service.processApproval(77L, approveAt(2, "HOD ok"), "HOD01", Set.of("WORKER_PROMOTION:APPROVE")))
                .isInstanceOf(AccessDeniedException.class);

        assertThat(p.getCurrentLevel()).isEqualTo(2);
        assertThat(p.getManagerNotes()).as("no remarks may be filed by a refused signer").isNull();
    }

    @Test
    @DisplayName("A client that sends no level still works, for backwards compatibility")
    void omittedLevelIsAccepted() {
        EmpWorkerGradePromotion p = requestAt(2, "PENDING_MANAGER");

        service.processApproval(77L, approveAt(null, "HOD ok"), "HOD01", Set.of("WORKER_PROMOTION:APPROVE_HOD"));

        assertThat(p.getManagerNotes()).isEqualTo("HOD ok");
        assertThat(p.getCurrentLevel()).isEqualTo(3);
    }

    // ── MD changes at final approval ─────────────────────────────────────────

    private static final Set<String> MD = Set.of("WORKER_PROMOTION:APPROVE_MD");

    private MasterWorkGrade grade(int id, String name, String wage) {
        MasterWorkGrade g = new MasterWorkGrade();
        g.setWorkGradeId(id);
        g.setGrade(name);
        g.setSalary(wage == null ? null : new BigDecimal(wage));
        when(masterWorkGradeRepository.findById(id)).thenReturn(Optional.of(g));
        return g;
    }

    /** 500 grade + 50 Multiskill increment, waiting for the MD. */
    private EmpWorkerGradePromotion multiskillRequestAt(int level, String status) {
        EmpWorkerGradePromotion p = requestAt(level, status);
        p.setProposedGrade(grade(1, "G2", "500"));
        p.setProposedSkill("Multiskill");
        p.setProposedBaseSalary(new BigDecimal("500"));
        p.setProposedIncrement(new BigDecimal("50"));
        p.setProposedTotalSalary(new BigDecimal("550"));
        when(gradeAssignmentRepository.findByEmployeeEmpNo("W001")).thenReturn(Optional.empty());
        return p;
    }

    private WorkerPromotionActionDTO revise(int level, Integer gradeId, String increment) {
        WorkerPromotionActionDTO dto = approveAt(level, "ok");
        dto.setRevisedGradeId(gradeId);
        dto.setRevisedIncrement(increment == null ? null : new BigDecimal(increment));
        return dto;
    }

    @Test
    @DisplayName("MD changes grade and increment: worker gets the new wage, the proposal is kept")
    void mdRevisesGradeAndIncrement() {
        EmpWorkerGradePromotion p = multiskillRequestAt(4, "PENDING_MD");
        grade(2, "G3", "600");

        var response = service.processApproval(77L, revise(4, 2, "75"), "MD01", MD);

        assertThat(p.getStatus()).isEqualTo("APPROVED");
        assertThat(p.getProposedTotalSalary()).isEqualByComparingTo("675");
        assertThat(response.getOriginalGradeName()).isEqualTo("G2");
        assertThat(response.getOriginalIncrement()).isEqualByComparingTo("50");
        assertThat(response.getOriginalTotalSalary()).isEqualByComparingTo("550");

        var saved = ArgumentCaptor.forClass(com.jeevantech.payroll.entity.employee.EmpWorkGradeAssignment.class);
        org.mockito.Mockito.verify(gradeAssignmentRepository).save(saved.capture());
        assertThat(saved.getValue().getWorkGrade().getGrade()).isEqualTo("G3");
        assertThat(saved.getValue().getIncrementSalary()).isEqualByComparingTo("75");
        assertThat(saved.getValue().getTotalSalary()).isEqualByComparingTo("675");
    }

    @Test
    @DisplayName("MD changes only the increment: the grade wage stays")
    void mdRevisesIncrementOnly() {
        EmpWorkerGradePromotion p = multiskillRequestAt(4, "PENDING_MD");
        service.processApproval(77L, revise(4, null, "0"), "MD01", MD);
        assertThat(p.getProposedTotalSalary()).isEqualByComparingTo("500");
        assertThat(p.getOriginalIncrement()).isEqualByComparingTo("50");
    }

    @Test
    @DisplayName("Sending the proposed values back is not recorded as a change")
    void unchangedValuesAreNotARevision() {
        EmpWorkerGradePromotion p = multiskillRequestAt(4, "PENDING_MD");
        service.processApproval(77L, revise(4, 1, "50.00"), "MD01", MD);
        assertThat(p.getStatus()).isEqualTo("APPROVED");
        assertThat(p.getOriginalGrade()).isNull();
        assertThat(p.getProposedTotalSalary()).isEqualByComparingTo("550");
    }

    @Test
    @DisplayName("No earlier level can change the grade or the increment, even holding the MD permission")
    void onlyTheMdStageMayRevise() {
        EmpWorkerGradePromotion p = multiskillRequestAt(3, "PENDING_GM");
        Set<String> all = Set.of("WORKER_PROMOTION:APPROVE_GM", "WORKER_PROMOTION:APPROVE_MD");
        assertThatThrownBy(() -> service.processApproval(77L, revise(3, null, "75"), "GM01", all))
                .isInstanceOf(ValidationException.class).hasMessageContaining("Managing Director");
        assertThatThrownBy(() -> service.processApproval(77L, revise(3, 1, null), "GM01", all))
                .isInstanceOf(ValidationException.class);
        assertThat(p.getStatus()).isEqualTo("PENDING_GM");
        assertThat(p.getProposedIncrement()).isEqualByComparingTo("50");
    }

    @Test
    @DisplayName("GM cannot revise a request that is waiting for the MD")
    void gmCannotReviseAtMdStage() {
        multiskillRequestAt(4, "PENDING_MD");
        assertThatThrownBy(() -> service.processApproval(77L, revise(4, null, "75"), "GM01",
                Set.of("WORKER_PROMOTION:APPROVE_GM"))).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("Invalid MD changes are refused and nothing is approved")
    void invalidRevisionsAreRefused() {
        EmpWorkerGradePromotion p = multiskillRequestAt(4, "PENDING_MD");
        p.setAdditionalProposedWorkGrades(Set.of(grade(3, "G4", "700")));
        grade(4, "G5", null);
        grade(5, "OLD", "400").setIsActive(0);

        for (WorkerPromotionActionDTO bad : List.of(
                revise(4, null, "-1"), revise(4, 3, null), revise(4, 4, null), revise(4, 5, null))) {
            assertThatThrownBy(() -> service.processApproval(77L, bad, "MD01", MD))
                    .isInstanceOf(ValidationException.class);
        }
        p.setProposedSkill("Skilled");
        assertThatThrownBy(() -> service.processApproval(77L, revise(4, null, "75"), "MD01", MD))
                .isInstanceOf(ValidationException.class).hasMessageContaining("Multiskill");
        org.mockito.Mockito.verify(gradeAssignmentRepository, org.mockito.Mockito.never()).save(any());
        org.mockito.Mockito.verify(promotionRepository, org.mockito.Mockito.never()).save(any());
    }
}
