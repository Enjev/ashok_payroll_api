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
import com.jeevantech.payroll.repository.master.MasterJobDetailRepository;
import com.jeevantech.payroll.repository.master.MasterWorkCapacityRepository;
import com.jeevantech.payroll.entity.master.MasterWorkCapacity;
import com.jeevantech.payroll.entity.master.MasterJobDetail;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MasterWorkGradeServiceImpl implements MasterWorkGradeService {

    private final MasterWorkGradeRepository repository;
    private final MasterWorkCapacityRepository workCapacityRepository;
    private final MasterJobDetailRepository jobDetailRepository;
    private final MasterDataMapper mapper;
    private final EntityManager entityManager;

    @Override
    @Transactional
    public WorkGradeResponse createWorkGrade(WorkGradeRequest request) {
        MasterWorkGrade entity = mapper.toWorkGradeEntity(request);
        repository.save(entity);
        entityManager.flush();
        entityManager.refresh(entity);
        return mapToResponseWithNames(entity);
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
        return mapToResponseWithNames(entity);
    }

    @Override
    public WorkGradeResponse getWorkGradeById(Integer id) {
        MasterWorkGrade entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Work Grade not found with id: " + id));
        return mapToResponseWithNames(entity);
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
        return page.map(this::mapToResponseWithNames);
    }

    @Override
    public List<WorkGradeResponse> getActiveWorkGrades() {
        return repository.findByIsActive(1).stream().map(this::mapToResponseWithNames).toList();
    }
    
    private WorkGradeResponse mapToResponseWithNames(MasterWorkGrade entity) {
        WorkGradeResponse response = mapper.toWorkGradeResponse(entity);
        if (entity.getWorkCapacityId() != null && !entity.getWorkCapacityId().isEmpty()) {
            List<String> capacityNames = workCapacityRepository.findAllById(
                    entity.getWorkCapacityId().stream().map(Long::intValue).toList()
            ).stream().map(MasterWorkCapacity::getCapacityName).toList();
            response.setWorkCapacityName(String.join(", ", capacityNames));
        }
        if (entity.getJobDetailId() != null && !entity.getJobDetailId().isEmpty()) {
            List<String> jobNames = jobDetailRepository.findAllById(
                    entity.getJobDetailId().stream().map(Long::intValue).toList()
            ).stream().map(MasterJobDetail::getJobDetailName).toList();
            response.setJobDetailName(String.join(", ", jobNames));
        }
        return response;
    }
}
