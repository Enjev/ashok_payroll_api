package com.jeevantech.payroll.service.master.impl;

import com.jeevantech.payroll.dto.request.master.WorkGradeRequest;
import com.jeevantech.payroll.dto.response.master.WorkGradeResponse;
import com.jeevantech.payroll.entity.master.MasterWorkGrade;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.mapper.master.MasterDataMapper;
import com.jeevantech.payroll.repository.master.MasterWorkGradeRepository;
import com.jeevantech.payroll.service.master.MasterWorkGradeService;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MasterWorkGradeServiceImpl implements MasterWorkGradeService {

    private final MasterWorkGradeRepository repository;
    private final MasterDataMapper mapper;
    private final EntityManager entityManager;

    @Override
    @Transactional
    public WorkGradeResponse createWorkGrade(WorkGradeRequest request) {
        MasterWorkGrade entity = mapper.toWorkGradeEntity(request);
        repository.save(entity);
        entityManager.flush();
        entityManager.refresh(entity);
        return mapper.toWorkGradeResponse(entity);
    }

    @Override
    @Transactional
    public WorkGradeResponse updateWorkGrade(Integer id, WorkGradeRequest request) {
        MasterWorkGrade entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Work Grade not found with id: " + id));
        mapper.updateWorkGradeFromRequest(request, entity);
        repository.save(entity);
        entityManager.flush();
        entityManager.refresh(entity);
        return mapper.toWorkGradeResponse(entity);
    }

    @Override
    public WorkGradeResponse getWorkGradeById(Integer id) {
        MasterWorkGrade entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Work Grade not found with id: " + id));
        return mapper.toWorkGradeResponse(entity);
    }

    @Override
    @Transactional
    public void deleteWorkGrade(Integer id) {
        if (!repository.existsById(id)) {
            throw new ResourceNotFoundException("Work Grade not found with id: " + id);
        }
        repository.deleteById(id);
    }

    @Override
    public Page<WorkGradeResponse> searchWorkGrades(String searchTerm, Pageable pageable) {
        Page<MasterWorkGrade> page;
        if (searchTerm != null && !searchTerm.trim().isEmpty()) {
            page = repository.search(searchTerm, pageable);
        } else {
            page = repository.findAll(pageable);
        }
        return page.map(mapper::toWorkGradeResponse);
    }

    @Override
    public List<WorkGradeResponse> getActiveWorkGrades() {
        return mapper.toWorkGradeResponseList(repository.findByIsActive(1));
    }
}
