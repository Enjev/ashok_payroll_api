package com.jeevantech.payroll.service.master.impl;

import com.jeevantech.payroll.dto.request.master.JobDetailRequest;
import com.jeevantech.payroll.dto.response.master.JobDetailResponse;
import com.jeevantech.payroll.entity.master.MasterJobDetail;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.mapper.master.MasterDataMapper;
import com.jeevantech.payroll.repository.master.MasterJobDetailRepository;
import com.jeevantech.payroll.service.master.MasterJobDetailService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MasterJobDetailServiceImpl implements MasterJobDetailService {

    private final MasterJobDetailRepository repository;
    private final MasterDataMapper mapper;

    @Override
    @Transactional
    public JobDetailResponse createJobDetail(JobDetailRequest request) {
        if (request.getJobDetailName() != null && repository.existsByJobDetailNameIgnoreCase(request.getJobDetailName().trim())) {
            throw new DuplicateResourceException("Value already exists");
        }
        MasterJobDetail entity = mapper.toJobDetailEntity(request);
        return mapper.toJobDetailResponse(repository.save(entity));
    }

    @Override
    @Transactional
    public JobDetailResponse updateJobDetail(Integer id, JobDetailRequest request) {
        MasterJobDetail entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job Detail not found with id: " + id));
        if (request.getJobDetailName() != null && repository.existsByJobDetailNameIgnoreCaseAndJobDetailIdNot(request.getJobDetailName().trim(), id)) {
            throw new DuplicateResourceException("Value already exists");
        }
        mapper.updateJobDetailFromRequest(request, entity);
        return mapper.toJobDetailResponse(repository.save(entity));
    }

    @Override
    public JobDetailResponse getJobDetailById(Integer id) {
        MasterJobDetail entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job Detail not found with id: " + id));
        return mapper.toJobDetailResponse(entity);
    }

    @Override
    @Transactional
    public void deleteJobDetail(Integer id) {
        if (!repository.existsById(id)) {
            throw new ResourceNotFoundException("Job Detail not found with id: " + id);
        }
        repository.deleteById(id);
    }

    @Override
    public Page<JobDetailResponse> searchJobDetails(String searchTerm, Pageable pageable) {
        Page<MasterJobDetail> page;
        if (searchTerm != null && !searchTerm.trim().isEmpty()) {
            page = repository.search(searchTerm, pageable);
        } else {
            page = repository.findAll(pageable);
        }
        return page.map(mapper::toJobDetailResponse);
    }

    @Override
    public List<JobDetailResponse> getActiveJobDetails() {
        return mapper.toJobDetailResponseList(repository.findByIsActive(1));
    }
}
