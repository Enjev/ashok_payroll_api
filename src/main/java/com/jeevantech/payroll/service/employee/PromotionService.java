package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.PromotionRequestDTO;
import com.jeevantech.payroll.dto.response.employee.PromotionResponseDTO;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.employee.EmpPromotion;
import com.jeevantech.payroll.entity.employee.EmpPromotionApproval;
import com.jeevantech.payroll.entity.employee.EmpReportingManager;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.exception.EmployeeNotFoundException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpPromotionApprovalRepository;
import com.jeevantech.payroll.repository.employee.EmpPromotionRepository;
import com.jeevantech.payroll.repository.employee.EmpReportingManagerRepository;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import com.jeevantech.payroll.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PromotionService {

    /**
     * Lifecycle: PENDING (travelling HOD -> GM -> MD, see current_stage) -> APPROVED (MD signed) -> APPLIED
     * on the effective date; or PENDING -> REJECTED at any stage.
     */
    public static final String PENDING = "PENDING";
    public static final String SUBMITTED = "SUBMITTED";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";
    public static final String APPLIED = "APPLIED";


    private final EmpPromotionRepository promotionRepository;
    private final EmpPromotionApprovalRepository approvalRepository;
    private final EmpJobDetailRepository jobDetailRepository;
    private final EmpMasterRepository empMasterRepository;
    private final EmpReportingManagerRepository reportingManagerRepository;
    private final MasterCommonLookupRepository lookupRepository;
    private final MasterSalaryCategoryRepository salaryCategoryRepository;
    private final TransactionTemplate transactionTemplate;

    /**
     * Saves a promotion as Level 1 of the approval chain. Nothing is applied here, whatever the
     * effective date: it must be approved by the HOD, then the GM, then the MD first.
     */
    @Transactional
    public void createPromotion(PromotionRequestDTO request) {
        EmpMaster employee = empMasterRepository.findById(request.getEmpNo())
                .orElseThrow(() -> new EmployeeNotFoundException(request.getEmpNo(), "empNo"));

        EmpJobDetail currentJobDetail = jobDetailRepository.findByEmployee_EmpNo(request.getEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("JobDetail", "empNo", request.getEmpNo()));

        String creator = currentActor();
        EmpPromotion promotion = EmpPromotion.builder()
                .employee(employee)
                .effectiveDate(request.getEffectiveDate())
                .promotionType(request.getPromotionType())
                .status(PENDING)
                .currentStage(PromotionApprovalChain.HOD)
                .submittedBy(creator)
                .oldDepartment(currentJobDetail.getDepartment())
                .oldDesignation(currentJobDetail.getDesignation())
                .oldDivision(currentJobDetail.getDivision())
                .oldSalaryCategory(currentJobDetail.getSalaryCategory())
                .build();

        if (request.getNewDepartment() != null) {
            Integer deptId = request.getNewDepartment();
            promotion.setNewDepartment(lookupRepository.findById(deptId)
                    .orElseThrow(() -> new ResourceNotFoundException("Lookup", "id", deptId)));
        }

        if (request.getNewDesignation() != null) {
            Integer desigId = request.getNewDesignation();
            promotion.setNewDesignation(lookupRepository.findById(desigId)
                    .orElseThrow(() -> new ResourceNotFoundException("Lookup", "id", desigId)));
        }

        if (request.getNewDivision() != null) {
            Integer divId = request.getNewDivision();
            promotion.setNewDivision(lookupRepository.findById(divId)
                    .orElseThrow(() -> new ResourceNotFoundException("Lookup", "id", divId)));
        }

        // Salary category is only relevant for WITH_SALARY promotions
        boolean isWithSalary = "WITH_SALARY".equals(request.getPromotionType());
        if (isWithSalary && request.getNewSalaryCategory() != null) {
            Integer catId = request.getNewSalaryCategory();
            promotion.setNewSalaryCategory(salaryCategoryRepository.findById(catId)
                    .orElseThrow(() -> new ResourceNotFoundException("SalaryCategory", "id", catId)));
        }

        // Requested managers are kept until the promotion is applied
        if (request.getNewReportingManager() != null && !request.getNewReportingManager().isEmpty()) {
            promotion.setNewReportingManagers(String.join(",", request.getNewReportingManager()));
        }

        EmpPromotion saved = promotionRepository.save(promotion);
        if (saved != null && saved.getId() != null) {
            approvalRepository.save(EmpPromotionApproval.builder()
                    .promotionId(saved.getId())
                    .stage(PromotionApprovalChain.SUPERVISOR)
                    .decision(SUBMITTED)
                    .decidedBy(creator)
                    .decidedAt(LocalDateTime.now())
                    .build());
        }
    }

    /** Replaces the job detail's reporting managers with the given emp_nos (priority = list order). */
    private void applyReportingManagers(EmpJobDetail jobDetail, EmpMaster employee, List<String> managerEmpNos) {
        reportingManagerRepository.deleteByEmpNo(employee.getEmpNo());
        reportingManagerRepository.flush();
        jobDetail.getReportingManagers().clear();

        for (int i = 0; i < managerEmpNos.size(); i++) {
            String managerEmpNo = managerEmpNos.get(i);
            EmpMaster manager = empMasterRepository.findById(managerEmpNo)
                    .orElseThrow(() -> new EmployeeNotFoundException(managerEmpNo, "empNo"));

            EmpReportingManager rm = EmpReportingManager.builder()
                    .jobDetail(jobDetail)
                    .employee(employee)
                    .empNo(employee.getEmpNo())
                    .manager(manager)
                    .priority(i + 1)
                    .build();

            jobDetail.getReportingManagers().add(rm);
        }
    }

    private static String currentActor() {
        return SecurityUtils.currentActorId().orElse("SYSTEM");
    }

    /** Promotions waiting at a stage the caller holds, each flagged with whether they may act on it. */
    @Transactional(readOnly = true)
    public List<PromotionResponseDTO> getAwaitingMyStage(String actor, Set<String> authorities) {
        List<String> stages = PromotionApprovalChain.stagesHeldBy(authorities);
        if (stages.isEmpty()) return List.of();
        return mapAll(promotionRepository.findByStatusAndCurrentStageInOrderByEffectiveDateAscIdAsc(PENDING, stages),
                actor, authorities);
    }

    /** Every promotion still travelling the chain (HR overview). */
    @Transactional(readOnly = true)
    public List<PromotionResponseDTO> getAllInProgress(String actor, Set<String> authorities) {
        return mapAll(promotionRepository.findByStatusAndCurrentStageInOrderByEffectiveDateAscIdAsc(
                PENDING, PromotionApprovalChain.STAGES), actor, authorities);
    }

    /**
     * Signs the stage the promotion stands at. HOD -> GM -> MD; after the MD the promotion is APPROVED
     * and applied by the daily job on its effective date (immediately when that date has arrived).
     *
     * @param stage optional stage the screen believed it was acting on
     */
    @Transactional
    public PromotionResponseDTO approvePromotion(Integer id, String stage, String remarks, String actor, Set<String> authorities) {
        EmpPromotion promotion = lockPending(id, "approved");
        List<EmpPromotionApproval> trail = approvalRepository.findByPromotionIdOrderByIdAsc(id);
        PromotionApprovalChain.assertCanAct(promotion.getCurrentStage(), stage, actor, creatorOf(promotion),
                authorities);
        rejectIfAlreadySigned(promotion.getCurrentStage(), trail);

        String signed = promotion.getCurrentStage();
        String note = PromotionApprovalChain.withOnBehalfNote(
                PromotionApprovalChain.onBehalfNote("Approved", signed, authorities), cleanRemarks(remarks));
        saveTrail(id, signed, APPROVED, actor, note);

        String next = PromotionApprovalChain.nextStage(signed);
        if (next != null) {
            promotion.setCurrentStage(next);
        } else {
            promotion.setCurrentStage(null);
            recordDecision(promotion, APPROVED, actor, note);
            if (!promotion.getEffectiveDate().isAfter(LocalDate.now())) {
                applyApproved(promotion, actor);
            }
        }
        return mapAll(List.of(promotionRepository.save(promotion)), actor, authorities).get(0);
    }

    /** Rejection at any stage ends the promotion as REJECTED. Remarks are mandatory. */
    @Transactional
    public PromotionResponseDTO rejectPromotion(Integer id, String stage, String remarks, String actor, Set<String> authorities) {
        EmpPromotion promotion = lockPending(id, "rejected");
        List<EmpPromotionApproval> trail = approvalRepository.findByPromotionIdOrderByIdAsc(id);
        PromotionApprovalChain.assertCanAct(promotion.getCurrentStage(), stage, actor, creatorOf(promotion),
                authorities);
        String userRemarks = cleanRemarks(remarks);
        if (userRemarks == null) {
            throw new ValidationException("Please enter remarks (the reason) when rejecting a promotion.");
        }
        String note = PromotionApprovalChain.withOnBehalfNote(
                PromotionApprovalChain.onBehalfNote("Rejected", promotion.getCurrentStage(), authorities), userRemarks);
        saveTrail(id, promotion.getCurrentStage(), REJECTED, actor, note);
        promotion.setCurrentStage(null);
        recordDecision(promotion, REJECTED, actor, note);
        return mapAll(List.of(promotionRepository.save(promotion)), actor, authorities).get(0);
    }

    private EmpPromotion lockPending(Integer id, String verb) {
        EmpPromotion promotion = promotionRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Promotion", "id", id));
        if (!PENDING.equals(promotion.getStatus())) {
            throw new ValidationException("Only a promotion waiting for approval can be " + verb
                    + ". Current status: " + promotion.getStatus());
        }
        return promotion;
    }

    private static String creatorOf(EmpPromotion promotion) {
        return promotion.getSubmittedBy() != null ? promotion.getSubmittedBy() : promotion.getCreatedBy();
    }

    /** Defensive: a stage that already has a recorded approval is never signed a second time. */
    private static void rejectIfAlreadySigned(String stage, List<EmpPromotionApproval> trail) {
        boolean signed = trail.stream().anyMatch(t -> APPROVED.equals(t.getDecision()) && stage.equals(t.getStage()));
        if (signed) {
            throw new ValidationException("This stage has already been approved. Reload the list.");
        }
    }

    private static String cleanRemarks(String remarks) {
        return remarks == null || remarks.isBlank() ? null : remarks.trim();
    }

    private void saveTrail(Integer promotionId, String stage, String decision, String actor, String remarks) {
        approvalRepository.save(EmpPromotionApproval.builder()
                .promotionId(promotionId).stage(stage).decision(decision)
                .decidedBy(actor).decidedAt(LocalDateTime.now()).remarks(remarks)
                .build());
    }

    private void recordDecision(EmpPromotion promotion, String status, String actor, String remarks) {
        promotion.setStatus(status);
        promotion.setDecidedBy(actor);
        promotion.setDecidedAt(LocalDateTime.now());
        promotion.setDecisionRemarks(remarks);
    }

    /**
     * Applies every APPROVED promotion whose effective date is today or earlier. Each promotion runs
     * in its own transaction under a row lock and is re-checked inside it, so a promotion is never
     * applied twice (re-runs, overlapping instances) and one bad row does not block the others.
     *
     * @return {applied, failed}
     */
    public int[] applyDuePromotions() {
        int applied = 0;
        int failed = 0;
        for (Integer id : promotionRepository.findDueApprovedIds(LocalDate.now())) {
            try {
                Boolean done = transactionTemplate.execute(status -> {
                    EmpPromotion promotion = promotionRepository.findByIdForUpdate(id).orElse(null);
                    if (promotion == null || !APPROVED.equals(promotion.getStatus()) || promotion.getAppliedAt() != null) {
                        return false;
                    }
                    applyApproved(promotion, "SYSTEM");
                    promotionRepository.save(promotion);
                    return true;
                });
                if (Boolean.TRUE.equals(done)) applied++;
            } catch (Exception e) {
                failed++;
                log.error("Could not apply promotion {}: {}", id, e.getMessage(), e);
            }
        }
        return new int[] { applied, failed };
    }

    /** Applies the promotion's department/designation/division/managers to the job detail and marks it APPLIED. */
    private void applyApproved(EmpPromotion promotion, String actor) {
        EmpMaster employee = promotion.getEmployee();
        EmpJobDetail jobDetail = jobDetailRepository.findByEmployee_EmpNo(employee.getEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("JobDetail", "empNo", employee.getEmpNo()));

        if (promotion.getNewDepartment() != null) jobDetail.setDepartment(promotion.getNewDepartment());
        if (promotion.getNewDesignation() != null) jobDetail.setDesignation(promotion.getNewDesignation());
        if (promotion.getNewDivision() != null) jobDetail.setDivision(promotion.getNewDivision());

        if (promotion.getNewReportingManagers() != null && !promotion.getNewReportingManagers().isBlank()) {
            List<String> managers = new ArrayList<>(Arrays.asList(promotion.getNewReportingManagers().split(",")));
            managers.removeIf(String::isBlank);
            applyReportingManagers(jobDetail, employee, managers);
        }
        jobDetailRepository.save(jobDetail);

        promotion.setStatus(APPLIED);
        promotion.setAppliedBy(actor);
        promotion.setAppliedAt(LocalDateTime.now());
    }

    @Transactional(readOnly = true)
    public List<PromotionResponseDTO> getPromotionHistory(String empNo) {
        return mapAll(promotionRepository.findByEmployeeEmpNoOrderByEffectiveDateDesc(empNo), null, Set.of());
    }

    private List<PromotionResponseDTO> mapAll(List<EmpPromotion> promotions, String actor, Set<String> authorities) {
        if (promotions.isEmpty()) return new ArrayList<>();
        List<Integer> ids = promotions.stream().map(EmpPromotion::getId).toList();
        Map<Integer, List<EmpPromotionApproval>> trails = approvalRepository.findByPromotionIdInOrderByIdAsc(ids)
                .stream().collect(Collectors.groupingBy(EmpPromotionApproval::getPromotionId));

        Set<String> empNos = new HashSet<>();
        trails.values().forEach(l -> l.forEach(t -> empNos.add(t.getDecidedBy())));
        promotions.forEach(p -> { if (p.getSubmittedBy() != null) empNos.add(p.getSubmittedBy()); });
        Map<String, String> names = new HashMap<>();
        empMasterRepository.findAllById(empNos).forEach(e -> names.put(e.getEmpNo(), e.getEmpName()));

        List<PromotionResponseDTO> out = new ArrayList<>();
        for (EmpPromotion p : promotions) {
            List<EmpPromotionApproval> trail = trails.getOrDefault(p.getId(), List.of());
            PromotionResponseDTO dto = mapToDTO(p, trail, names);
            if (PENDING.equals(p.getStatus()) && actor != null) {
                String reason = PromotionApprovalChain.refusalReason(p.getCurrentStage(), null, actor,
                        creatorOf(p), authorities);
                dto.setCanAct(reason == null);
                dto.setActionBlockedReason(reason);
            }
            out.add(dto);
        }
        return out;
    }

    private PromotionResponseDTO mapToDTO(EmpPromotion entity, List<EmpPromotionApproval> trail, Map<String, String> names) {
        PromotionResponseDTO dto = new PromotionResponseDTO();
        dto.setId(entity.getId());
        dto.setEmpNo(entity.getEmployee().getEmpNo());
        dto.setEmpName(entity.getEmployee().getEmpName());
        dto.setEffectiveDate(entity.getEffectiveDate());
        dto.setPromotionType(entity.getPromotionType());
        dto.setStatus(entity.getStatus());
        dto.setCurrentStage(entity.getCurrentStage());
        dto.setCurrentStageLabel(entity.getCurrentStage() != null ? PromotionApprovalChain.label(entity.getCurrentStage()) : null);
        dto.setSubmittedBy(entity.getSubmittedBy());
        dto.setSubmittedByName(names.get(entity.getSubmittedBy()));

        for (EmpPromotionApproval t : trail) {
            PromotionResponseDTO.Approval a = new PromotionResponseDTO.Approval();
            a.setStage(t.getStage());
            a.setStageLabel(PromotionApprovalChain.label(t.getStage()));
            a.setDecision(t.getDecision());
            a.setDecidedBy(t.getDecidedBy());
            a.setDecidedByName(names.get(t.getDecidedBy()));
            a.setDecidedAt(t.getDecidedAt() != null ? t.getDecidedAt().toString() : null);
            a.setRemarks(t.getRemarks());
            dto.getApprovals().add(a);
        }

        if (entity.getOldDepartment() != null) dto.setOldDepartmentName(entity.getOldDepartment().getLookupValue());
        if (entity.getNewDepartment() != null) dto.setNewDepartmentName(entity.getNewDepartment().getLookupValue());

        if (entity.getOldDesignation() != null) dto.setOldDesignationName(entity.getOldDesignation().getLookupValue());
        if (entity.getNewDesignation() != null) dto.setNewDesignationName(entity.getNewDesignation().getLookupValue());

        if (entity.getOldDivision() != null) dto.setOldDivisionName(entity.getOldDivision().getLookupValue());
        if (entity.getNewDivision() != null) dto.setNewDivisionName(entity.getNewDivision().getLookupValue());

        if (entity.getOldSalaryCategory() != null) dto.setOldSalaryCategoryName(entity.getOldSalaryCategory().getCategoryName());
        if (entity.getNewSalaryCategory() != null) dto.setNewSalaryCategoryName(entity.getNewSalaryCategory().getCategoryName());

        dto.setCreatedAt(entity.getCreatedDateTime() != null ? entity.getCreatedDateTime().toString() : null);
        dto.setDecidedBy(entity.getDecidedBy());
        dto.setDecidedAt(entity.getDecidedAt() != null ? entity.getDecidedAt().toString() : null);
        dto.setDecisionRemarks(entity.getDecisionRemarks());
        dto.setAppliedBy(entity.getAppliedBy());
        dto.setAppliedAt(entity.getAppliedAt() != null ? entity.getAppliedAt().toString() : null);
        return dto;
    }
}
