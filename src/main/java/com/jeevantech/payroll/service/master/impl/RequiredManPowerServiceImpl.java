package com.jeevantech.payroll.service.master.impl;

import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.master.RequiredManPowerRequest;
import com.jeevantech.payroll.dto.master.RequiredManPowerResponse;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.master.RequiredManPower;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import com.jeevantech.payroll.repository.master.RequiredManPowerRepository;
import com.jeevantech.payroll.service.master.RequiredManPowerService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class RequiredManPowerServiceImpl implements RequiredManPowerService {

    private final RequiredManPowerRepository requiredManPowerRepository;
    private final MasterCommonLookupRepository lookupRepository;
    private final MasterShiftRepository shiftRepository;

    @Override
    @Transactional
    public RequiredManPowerResponse create(RequiredManPowerRequest request) {
        if (requiredManPowerRepository.existsByCombination(request.getDivisionId(), request.getDepartmentId(), request.getShiftId(), null)) {
            throw new DuplicateResourceException("A record with the same Division, Department, and Shift already exists.");
        }
        RequiredManPower entity = new RequiredManPower();
        mapToEntity(request, entity);
        entity = requiredManPowerRepository.save(entity);
        return mapToResponse(entity);
    }

    @Override
    @Transactional
    public RequiredManPowerResponse update(Integer id, RequiredManPowerRequest request) {
        if (requiredManPowerRepository.existsByCombination(request.getDivisionId(), request.getDepartmentId(), request.getShiftId(), id)) {
            throw new DuplicateResourceException("A record with the same Division, Department, and Shift already exists.");
        }
        RequiredManPower entity = requiredManPowerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("RequiredManPower not found for id: " + id));
        mapToEntity(request, entity);
        entity = requiredManPowerRepository.save(entity);
        return mapToResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public RequiredManPowerResponse getById(Integer id) {
        RequiredManPower entity = requiredManPowerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("RequiredManPower not found for id: " + id));
        return mapToResponse(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<RequiredManPowerResponse> search(String search, Boolean isActive, Pageable pageable) {
        Specification<RequiredManPower> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (isActive != null) {
                predicates.add(cb.equal(root.get("isActive"), isActive));
            }
            if (search != null && !search.trim().isEmpty()) {
                String pattern = "%" + search.toLowerCase() + "%";
                Predicate divName = cb.like(cb.lower(root.get("division").get("lookupValue")), pattern);
                Predicate deptName = cb.like(cb.lower(root.get("department").get("lookupValue")), pattern);
                Predicate shiftName = cb.like(cb.lower(root.get("shift").get("shiftName")), pattern);
                predicates.add(cb.or(divName, deptName, shiftName));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<RequiredManPower> page = requiredManPowerRepository.findAll(spec, pageable);
        List<RequiredManPowerResponse> content = page.getContent().stream()
                .map(this::mapToResponse)
                .toList();

        return PagedResponse.from(page, content);
    }

    private void mapToEntity(RequiredManPowerRequest request, RequiredManPower entity) {
        MasterCommonLookup division = lookupRepository.findById(request.getDivisionId())
                .orElseThrow(() -> new ResourceNotFoundException("Division not found"));
        MasterCommonLookup department = lookupRepository.findById(request.getDepartmentId())
                .orElseThrow(() -> new ResourceNotFoundException("Department not found"));
        MasterShift shift = shiftRepository.findById(request.getShiftId())
                .orElseThrow(() -> new ResourceNotFoundException("Shift not found"));

        entity.setDivision(division);
        entity.setDepartment(department);
        entity.setShift(shift);
        entity.setManPowerNeeded(request.getManPowerNeeded());
        entity.setWeekoffManPower(request.getWeekoffManPower());
        entity.setAbsentees(request.getAbsentees());
        
        if (request.getIsActive() != null) {
            entity.setIsActive(request.getIsActive());
        }
    }

    private RequiredManPowerResponse mapToResponse(RequiredManPower entity) {
        RequiredManPowerResponse response = new RequiredManPowerResponse();
        response.setId(entity.getId());
        
        if (entity.getDivision() != null) {
            response.setDivisionId(entity.getDivision().getLookupId());
            response.setDivisionName(entity.getDivision().getLookupValue());
        }
        
        if (entity.getDepartment() != null) {
            response.setDepartmentId(entity.getDepartment().getLookupId());
            response.setDepartmentName(entity.getDepartment().getLookupValue());
        }
        
        if (entity.getShift() != null) {
            response.setShiftId(entity.getShift().getShiftId());
            response.setShiftName(entity.getShift().getShiftName());
        }
        
        response.setManPowerNeeded(entity.getManPowerNeeded());
        response.setWeekoffManPower(entity.getWeekoffManPower());
        response.setAbsentees(entity.getAbsentees());
        response.setIsActive(entity.getIsActive());
        return response;
    }
}
