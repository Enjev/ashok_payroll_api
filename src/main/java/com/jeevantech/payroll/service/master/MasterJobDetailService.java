package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.JobDetailRequest;
import com.jeevantech.payroll.dto.response.master.JobDetailResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface MasterJobDetailService {
    JobDetailResponse createJobDetail(JobDetailRequest request);
    JobDetailResponse updateJobDetail(Integer id, JobDetailRequest request);
    JobDetailResponse getJobDetailById(Integer id);
    void deleteJobDetail(Integer id);
    Page<JobDetailResponse> searchJobDetails(String searchTerm, Pageable pageable);
    List<JobDetailResponse> getActiveJobDetails();
}
