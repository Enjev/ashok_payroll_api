package com.jeevantech.payroll.service.master.impl;

import com.jeevantech.payroll.dto.master.bonus.BonusMasterRequest;
import com.jeevantech.payroll.dto.master.bonus.BonusMasterResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.entity.master.BonusMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.BonusMasterRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import com.jeevantech.payroll.service.master.BonusMasterService;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class BonusMasterServiceImpl implements BonusMasterService {

    private final BonusMasterRepository bonusMasterRepository;
    private final MasterBranchRepository branchRepository;
    private final MasterSalaryCategoryRepository salaryCategoryRepository;

    @Override
    @Transactional
    public BonusMasterResponse createBonusMaster(BonusMasterRequest request) {
        log.info("Creating Bonus Master for branchId: {} and salaryCategoryId: {}", request.getBranchId(), request.getSalaryCategoryId());

        validateMonths(request.getFromMonth(), request.getToMonth());

        if (bonusMasterRepository.existsOverlappingPeriod(request.getBranchId(), request.getSalaryCategoryId(),
                request.getFromMonth(), request.getToMonth(), null)) {
            throw new DuplicateResourceException("A Bonus Master record already exists for this Branch and Salary Category in an overlapping period ("
                    + request.getFromMonth() + " to " + request.getToMonth() + ").");
        }

        MasterBranch branch = branchRepository.findById(request.getBranchId())
                .orElseThrow(() -> new ResourceNotFoundException("Branch", "id", request.getBranchId()));

        MasterSalaryCategory salaryCategory = salaryCategoryRepository.findById(request.getSalaryCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Salary Category", "id", request.getSalaryCategoryId()));

        BonusMaster entity = BonusMaster.builder()
                .branch(branch)
                .salaryCategory(salaryCategory)
                .fromMonth(request.getFromMonth())
                .toMonth(request.getToMonth())
                .bonusPercentage(request.getBonusPercentage())
                .exGratia(request.getExGratia())
                .build();

        BonusMaster saved = bonusMasterRepository.save(entity);
        return mapToResponse(saved);
    }

    @Override
    @Transactional
    public BonusMasterResponse updateBonusMaster(Long id, BonusMasterRequest request) {
        log.info("Updating Bonus Master with id: {}", id);

        validateMonths(request.getFromMonth(), request.getToMonth());

        BonusMaster entity = bonusMasterRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Bonus Master", "id", id));

        if (bonusMasterRepository.existsOverlappingPeriod(request.getBranchId(), request.getSalaryCategoryId(),
                request.getFromMonth(), request.getToMonth(), id)) {
            throw new DuplicateResourceException("Another Bonus Master record already exists for this Branch and Salary Category in an overlapping period ("
                    + request.getFromMonth() + " to " + request.getToMonth() + ").");
        }

        MasterBranch branch = branchRepository.findById(request.getBranchId())
                .orElseThrow(() -> new ResourceNotFoundException("Branch", "id", request.getBranchId()));

        MasterSalaryCategory salaryCategory = salaryCategoryRepository.findById(request.getSalaryCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Salary Category", "id", request.getSalaryCategoryId()));

        entity.setBranch(branch);
        entity.setSalaryCategory(salaryCategory);
        entity.setFromMonth(request.getFromMonth());
        entity.setToMonth(request.getToMonth());
        entity.setBonusPercentage(request.getBonusPercentage());
        entity.setExGratia(request.getExGratia());

        BonusMaster updated = bonusMasterRepository.save(entity);
        return mapToResponse(updated);
    }

    @Override
    @Transactional(readOnly = true)
    public BonusMasterResponse getBonusMasterById(Long id) {
        BonusMaster entity = bonusMasterRepository.findWithDetailsById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Bonus Master", "id", id));
        return mapToResponse(entity);
    }

    @Override
    @Transactional
    public void deleteBonusMaster(Long id) {
        log.info("Deleting Bonus Master with id: {}", id);
        if (!bonusMasterRepository.existsById(id)) {
            throw new ResourceNotFoundException("Bonus Master", "id", id);
        }
        bonusMasterRepository.deleteById(id);
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<BonusMasterResponse> getPagedBonusMasters(String searchTerm, Integer branchId, Integer salaryCategoryId, Pageable pageable) {
        Specification<BonusMaster> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            Join<BonusMaster, MasterBranch> branchJoin = root.join("branch", JoinType.INNER);
            Join<BonusMaster, MasterSalaryCategory> categoryJoin = root.join("salaryCategory", JoinType.INNER);

            if (branchId != null) {
                predicates.add(cb.equal(branchJoin.get("branchId"), branchId));
            }

            if (salaryCategoryId != null) {
                predicates.add(cb.equal(categoryJoin.get("id"), salaryCategoryId));
            }

            if (searchTerm != null && !searchTerm.trim().isEmpty()) {
                String term = "%" + searchTerm.trim().toLowerCase() + "%";
                Predicate branchMatch = cb.like(cb.lower(branchJoin.get("branchName")), term);
                Predicate branchCodeMatch = cb.like(cb.lower(branchJoin.get("branchCode")), term);
                Predicate categoryMatch = cb.like(cb.lower(categoryJoin.get("categoryName")), term);
                predicates.add(cb.or(branchMatch, branchCodeMatch, categoryMatch));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<BonusMaster> page = bonusMasterRepository.findAll(spec, pageable);
        List<BonusMasterResponse> content = page.getContent().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());

        return PagedResponse.<BonusMasterResponse>builder()
                .content(content)
                .page(page.getNumber())
                .size(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .first(page.isFirst())
                .last(page.isLast())
                .hasNext(page.hasNext())
                .hasPrevious(page.hasPrevious())
                .build();
    }

    private void validateMonths(String fromMonth, String toMonth) {
        if (fromMonth == null || toMonth == null) {
            return;
        }
        try {
            YearMonth start = YearMonth.parse(fromMonth);
            YearMonth end = YearMonth.parse(toMonth);
            if (start.isAfter(end)) {
                throw new ValidationException("From Month cannot be greater than To Month");
            }
            long monthsBetween = ChronoUnit.MONTHS.between(start, end) + 1;
            if (monthsBetween != 12) {
                throw new ValidationException("Bonus period must be exactly 12 months (e.g., April to next March). Currently selected: " + monthsBetween + " month(s).");
            }
        } catch (DateTimeParseException e) {
            throw new ValidationException("Invalid month format. Expected YYYY-MM");
        }
    }

    private BonusMasterResponse mapToResponse(BonusMaster entity) {
        MasterBranch branch = entity.getBranch();
        MasterSalaryCategory category = entity.getSalaryCategory();

        return BonusMasterResponse.builder()
                .id(entity.getId())
                .branchId(branch != null ? branch.getBranchId() : null)
                .branchName(branch != null ? branch.getBranchName() : null)
                .branchCode(branch != null ? branch.getBranchCode() : null)
                .salaryCategoryId(category != null ? category.getId() : null)
                .salaryCategoryName(category != null ? category.getCategoryName() : null)
                .fromMonth(entity.getFromMonth())
                .toMonth(entity.getToMonth())
                .bonusPercentage(entity.getBonusPercentage())
                .exGratia(entity.getExGratia())
                .createdDateTime(entity.getCreatedDateTime())
                .updatedDateTime(entity.getUpdatedDateTime())
                .build();
    }
}