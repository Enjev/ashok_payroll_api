package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.WorkerPromotionActionDTO;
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

import java.time.LocalDate;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;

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

    @Test
    @DisplayName("HOD cannot sign off a request still awaiting the supervisor")
    void hodCannotActWhileSupervisorPending() {
        requestAt(1, "PENDING_SUPERVISOR");

        assertThatThrownBy(() ->
                service.processApproval(77L, approveAt(2, "HOD says fine"), "HOD01", Set.of()))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Supervisor sign-off")
                .hasMessageContaining("cannot be");
    }

    @Test
    @DisplayName("MD cannot skip straight to final approval from level 2")
    void mdCannotSkipToFinalApproval() {
        requestAt(2, "PENDING_MANAGER");

        assertThatThrownBy(() ->
                service.processApproval(77L, approveAt(4, "MD approves"), "MD01", Set.of()))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Head of the Department");
    }

    @Test
    @DisplayName("Supervisor's remarks are filed as the supervisor's and survive the HOD's sign-off")
    void eachLevelKeepsItsOwnRemarks() {
        EmpWorkerGradePromotion p = requestAt(1, "PENDING_SUPERVISOR");

        // L1 signs
        service.processApproval(77L, approveAt(1, "Supervisor: consistent output"), "SUP01", Set.of());
        assertThat(p.getSupervisorNotes()).isEqualTo("Supervisor: consistent output");
        assertThat(p.getSupervisorEmpNo()).isEqualTo("SUP01");
        assertThat(p.getCurrentLevel()).isEqualTo(2);
        assertThat(p.getStatus()).isEqualTo("PENDING_MANAGER");

        // L2 signs — must not overwrite L1's remarks
        service.processApproval(77L, approveAt(2, "HOD: endorsed"), "HOD01", Set.of());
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

        service.processApproval(77L, approveAt(2, "HOD ok"), "HOD01", Set.of());

        assertThat(p.getCurrentLevel()).isEqualTo(3);
        assertThat(p.getStatus()).isEqualTo("PENDING_GM");
        assertThat(p.getGmNotes()).as("GM has not acted yet").isNull();
        assertThat(p.getMdNotes()).as("MD has not acted yet").isNull();
    }

    @Test
    @DisplayName("A client that sends no level still works, for backwards compatibility")
    void omittedLevelIsAccepted() {
        EmpWorkerGradePromotion p = requestAt(2, "PENDING_MANAGER");

        service.processApproval(77L, approveAt(null, "HOD ok"), "HOD01", Set.of());

        assertThat(p.getManagerNotes()).isEqualTo("HOD ok");
        assertThat(p.getCurrentLevel()).isEqualTo(3);
    }
}
