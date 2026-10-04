package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.response.employee.PromotionResponseDTO;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.employee.EmpPromotion;
import com.jeevantech.payroll.entity.employee.EmpPromotionApproval;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpPromotionApprovalRepository;
import com.jeevantech.payroll.repository.employee.EmpPromotionRepository;
import com.jeevantech.payroll.repository.employee.EmpReportingManagerRepository;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Sequencing rules of the promotion approval chain: creation (L1) -> HOD -> GM -> MD. No database. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Promotion approval chain")
class PromotionApprovalWorkflowTest {

    private static final Set<String> HOD = Set.of("PROMOTION_APPROVAL:APPROVE_HOD");
    private static final Set<String> GM = Set.of("PROMOTION_APPROVAL:APPROVE_GM");
    private static final Set<String> MD = Set.of("PROMOTION_APPROVAL:APPROVE_MD");
    private static final Set<String> GM_LEVEL = Set.of("PROMOTION_APPROVAL:APPROVE_HOD", "PROMOTION_APPROVAL:APPROVE_GM");
    private static final Set<String> ADMIN = Set.of(
            "PROMOTION_APPROVAL:APPROVE_HOD", "PROMOTION_APPROVAL:APPROVE_GM", "PROMOTION_APPROVAL:APPROVE_MD");

    @Mock private EmpPromotionRepository promotionRepository;
    @Mock private EmpPromotionApprovalRepository approvalRepository;
    @Mock private EmpJobDetailRepository jobDetailRepository;
    @Mock private EmpMasterRepository empMasterRepository;
    @Mock private EmpReportingManagerRepository reportingManagerRepository;
    @Mock private MasterCommonLookupRepository lookupRepository;
    @Mock private MasterSalaryCategoryRepository salaryCategoryRepository;
    @Mock private TransactionTemplate transactionTemplate;

    @InjectMocks private PromotionService service;

    private final List<EmpPromotionApproval> trail = new ArrayList<>();
    private EmpPromotion promotion;

    @BeforeEach
    void setUp() {
        EmpMaster emp = new EmpMaster();
        emp.setEmpNo("E100");
        promotion = EmpPromotion.builder()
                .id(5).employee(emp).effectiveDate(LocalDate.now().plusDays(10))
                .promotionType("WITHOUT_SALARY").status("PENDING").currentStage("HOD").submittedBy("SUP1").build();
        when(promotionRepository.findByIdForUpdate(5)).thenAnswer(i -> Optional.of(promotion));
        when(promotionRepository.save(any(EmpPromotion.class))).thenAnswer(i -> i.getArgument(0));
        when(approvalRepository.findByPromotionIdOrderByIdAsc(5)).thenAnswer(i -> new ArrayList<>(trail));
        when(approvalRepository.findByPromotionIdInOrderByIdAsc(any())).thenAnswer(i -> new ArrayList<>(trail));
        when(approvalRepository.save(any(EmpPromotionApproval.class))).thenAnswer(i -> {
            EmpPromotionApproval a = i.getArgument(0);
            trail.add(a);
            return a;
        });
        when(empMasterRepository.findAllById(any())).thenReturn(List.of());
    }

    private void at(String stage, String... earlierApprovers) {
        promotion.setCurrentStage(stage);
        for (String who : earlierApprovers) {
            trail.add(EmpPromotionApproval.builder().promotionId(5).stage("X").decision("APPROVED")
                    .decidedBy(who).decidedAt(LocalDateTime.now()).build());
        }
    }

    @Test
    @DisplayName("HOD approval moves it to GM, then MD; the promotion stays PENDING")
    void happyPathAdvancesStageByStage() {
        PromotionResponseDTO afterHod = service.approvePromotion(5, "HOD", "ok", "HOD1", HOD);
        assertThat(afterHod.getCurrentStage()).isEqualTo("GM");
        assertThat(promotion.getStatus()).isEqualTo("PENDING");

        PromotionResponseDTO afterGm = service.approvePromotion(5, null, null, "GM1", GM);
        assertThat(afterGm.getCurrentStage()).isEqualTo("MD");
        assertThat(promotion.getStatus()).isEqualTo("PENDING");
        assertThat(trail).extracting(EmpPromotionApproval::getStage).containsExactly("HOD", "GM");
    }

    @Test
    @DisplayName("Stages cannot be skipped: acting on a later stage while waiting at HOD is refused")
    void outOfOrderRefused() {
        assertThatThrownBy(() -> service.approvePromotion(5, "GM", null, "GM1", GM))
                .isInstanceOf(ValidationException.class).hasMessageContaining("out of order");
        assertThat(promotion.getCurrentStage()).isEqualTo("HOD");
        assertThat(trail).isEmpty();
    }

    @Test
    @DisplayName("MD cannot skip HOD and GM: one approval signs only the current stage")
    void mdCannotSkip() {
        PromotionResponseDTO r = service.approvePromotion(5, null, null, "MD1", MD);
        assertThat(r.getStatus()).isEqualTo("PENDING");
        assertThat(promotion.getCurrentStage()).isEqualTo("GM");
        assertThat(trail).extracting(EmpPromotionApproval::getStage).containsExactly("HOD");
        assertThatThrownBy(() -> service.approvePromotion(5, "MD", null, "MD1", MD))
                .isInstanceOf(ValidationException.class).hasMessageContaining("out of order");
    }

    @Test
    @DisplayName("A screen acting on a stale stage is refused")
    void staleStageRefused() {
        at("GM", "HOD1");
        assertThatThrownBy(() -> service.approvePromotion(5, "HOD", null, "GM1", GM))
                .isInstanceOf(ValidationException.class).hasMessageContaining("out of order");
    }

    @Test
    @DisplayName("The creator can never approve or reject, at any stage and at any level")
    void creatorRefused() {
        for (String stage : List.of("HOD", "GM", "MD")) {
            promotion.setCurrentStage(stage);
            for (Set<String> auths : List.of(HOD, GM_LEVEL, ADMIN)) {
                assertThatThrownBy(() -> service.approvePromotion(5, null, null, "SUP1", auths))
                        .isInstanceOf(ValidationException.class).hasMessageContaining("created");
                assertThatThrownBy(() -> service.rejectPromotion(5, null, "no", "SUP1", auths))
                        .isInstanceOf(ValidationException.class).hasMessageContaining("created");
            }
        }
        assertThat(trail).isEmpty();
    }

    @Test
    @DisplayName("HOD level can sign only the HOD stage")
    void hodOnlyHodStage() {
        service.approvePromotion(5, null, null, "HOD1", HOD);
        assertThat(promotion.getCurrentStage()).isEqualTo("GM");
        assertThatThrownBy(() -> service.approvePromotion(5, null, null, "HOD2", HOD))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("General Manager or Managing Director")
                .hasMessageContaining("only approve the HOD stage");
        assertThatThrownBy(() -> service.rejectPromotion(5, null, "no", "HOD2", HOD))
                .isInstanceOf(ValidationException.class);
        promotion.setCurrentStage("MD");
        assertThatThrownBy(() -> service.approvePromotion(5, null, null, "HOD2", HOD))
                .isInstanceOf(ValidationException.class).hasMessageContaining("Managing Director");
        assertThat(trail).hasSize(1);
    }

    @Test
    @DisplayName("GM level can sign HOD (on behalf) and GM, not MD")
    void gmSignsHodAndGmNotMd() {
        service.approvePromotion(5, null, "fine", "GM1", GM_LEVEL);
        assertThat(promotion.getCurrentStage()).isEqualTo("GM");
        assertThat(trail.get(0).getRemarks()).isEqualTo("Approved on behalf of HOD by a GM-level approver. fine");
        service.approvePromotion(5, null, null, "GM1", GM_LEVEL);
        assertThat(promotion.getCurrentStage()).isEqualTo("MD");
        assertThat(trail.get(1).getRemarks()).isNull();
        assertThatThrownBy(() -> service.approvePromotion(5, null, null, "GM1", GM_LEVEL))
                .isInstanceOf(ValidationException.class).hasMessageContaining("Managing Director");
        assertThat(promotion.getCurrentStage()).isEqualTo("MD");
    }

    @Test
    @DisplayName("MD level signs every stage in turn, the same person consecutively, with on-behalf remarks")
    void mdSignsAllStages() {
        service.approvePromotion(5, null, null, "ADM1", ADMIN);
        assertThat(promotion.getCurrentStage()).isEqualTo("GM");
        service.approvePromotion(5, null, "ok", "ADM1", ADMIN);
        assertThat(promotion.getCurrentStage()).isEqualTo("MD");
        PromotionResponseDTO done = service.approvePromotion(5, null, "final", "ADM1", ADMIN);
        assertThat(done.getStatus()).isEqualTo("APPROVED");
        assertThat(trail).extracting(EmpPromotionApproval::getStage).containsExactly("HOD", "GM", "MD");
        assertThat(trail.get(0).getRemarks()).isEqualTo("Approved on behalf of HOD by an MD-level approver");
        assertThat(trail.get(1).getRemarks()).isEqualTo("Approved on behalf of GM by an MD-level approver. ok");
        assertThat(trail.get(2).getRemarks()).isEqualTo("final");
    }

    @Test
    @DisplayName("A stage that already has an approval is never signed twice")
    void sameStageNotSignedTwice() {
        trail.add(EmpPromotionApproval.builder().promotionId(5).stage("HOD").decision("APPROVED")
                .decidedBy("HOD1").decidedAt(LocalDateTime.now()).build());
        assertThatThrownBy(() -> service.approvePromotion(5, null, null, "ADM1", ADMIN))
                .isInstanceOf(ValidationException.class).hasMessageContaining("already been approved");
    }

    @Test
    @DisplayName("Rejection at any stage ends it as REJECTED with remarks")
    void rejectEndsIt() {
        at("GM", "HOD1");
        PromotionResponseDTO result = service.rejectPromotion(5, null, "Not justified", "GM1", GM);
        assertThat(result.getStatus()).isEqualTo("REJECTED");
        assertThat(promotion.getCurrentStage()).isNull();
        assertThat(promotion.getDecisionRemarks()).isEqualTo("Not justified");
        assertThat(promotion.getDecidedBy()).isEqualTo("GM1");
        assertThat(trail).last().extracting(EmpPromotionApproval::getDecision).isEqualTo("REJECTED");

        assertThatThrownBy(() -> service.approvePromotion(5, null, null, "MD1", MD))
                .isInstanceOf(ValidationException.class).hasMessageContaining("REJECTED");
    }

    @Test
    @DisplayName("Rejecting without remarks is refused")
    void rejectNeedsRemarks() {
        assertThatThrownBy(() -> service.rejectPromotion(5, null, "  ", "HOD1", HOD))
                .isInstanceOf(ValidationException.class).hasMessageContaining("remarks");
        assertThat(promotion.getStatus()).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("MD approval makes it APPROVED (future date: not applied yet)")
    void mdApprovalApproves() {
        at("MD", "HOD1", "GM1");
        PromotionResponseDTO result = service.approvePromotion(5, "MD", "go", "MD1", MD);
        assertThat(result.getStatus()).isEqualTo("APPROVED");
        assertThat(promotion.getCurrentStage()).isNull();
        assertThat(promotion.getAppliedAt()).isNull();
        verify(jobDetailRepository, never()).save(any());
    }

    @Test
    @DisplayName("MD approval on a date that has arrived applies it immediately")
    void mdApprovalAppliesWhenDue() {
        promotion.setEffectiveDate(LocalDate.now());
        at("MD", "HOD1", "GM1");
        EmpJobDetail job = new EmpJobDetail();
        when(jobDetailRepository.findByEmployee_EmpNo("E100")).thenReturn(Optional.of(job));

        PromotionResponseDTO result = service.approvePromotion(5, null, null, "MD1", MD);
        assertThat(result.getStatus()).isEqualTo("APPLIED");
        assertThat(promotion.getAppliedBy()).isEqualTo("MD1");
        verify(jobDetailRepository).save(job);
    }

    @Test
    @DisplayName("A caller without the stage's permission is refused")
    void wrongRoleRefused() {
        assertThatThrownBy(() -> service.approvePromotion(5, null, null, "X1", Set.of("EMPLOYEE:APPROVE")))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("The waiting list flags promotions the caller cannot act on")
    void listFlagsBlocked() {
        when(promotionRepository.findByStatusAndCurrentStageInOrderByEffectiveDateAscIdAsc(any(), any()))
                .thenReturn(List.of(promotion));
        PromotionResponseDTO mine = service.getAwaitingMyStage("HOD1", HOD).get(0);
        assertThat(mine.isCanAct()).isTrue();
        PromotionResponseDTO creator = service.getAwaitingMyStage("SUP1", HOD).get(0);
        assertThat(creator.isCanAct()).isFalse();
        assertThat(creator.getActionBlockedReason()).contains("created");
        promotion.setCurrentStage("GM");
        PromotionResponseDTO tooHigh = service.getAwaitingMyStage("HOD1", HOD).get(0);
        assertThat(tooHigh.isCanAct()).isFalse();
        assertThat(tooHigh.getActionBlockedReason()).contains("only approve the HOD stage");
        assertThat(service.getAwaitingMyStage("GM1", GM_LEVEL).get(0).isCanAct()).isTrue();
        promotion.setCurrentStage("MD");
        verify(promotionRepository, org.mockito.Mockito.atLeastOnce())
                .findByStatusAndCurrentStageInOrderByEffectiveDateAscIdAsc(any(), org.mockito.ArgumentMatchers.eq(List.of("HOD", "GM")));
        assertThat(service.getAwaitingMyStage("X", Set.of())).isEmpty();
    }
}
