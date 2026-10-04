package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.HelperCertificateRequest;
import com.jeevantech.payroll.dto.response.employee.HelperCertificateResponse;
import com.jeevantech.payroll.dto.response.employee.HelperSummaryResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

public interface HelperService {

    List<HelperSummaryResponse> getUnder18Helpers(
            String searchTerm,
            Integer departmentId,
            Integer branchId,
            Integer divisionId,
            Integer designationId,
            Integer salaryCategoryId,
            String certificateStatus,
            String gender,
            Integer accommodationId);

    Page<HelperSummaryResponse> getUnder18HelpersPaged(
            String searchTerm,
            Integer departmentId,
            Integer branchId,
            Integer divisionId,
            Integer designationId,
            Integer salaryCategoryId,
            String certificateStatus,
            String gender,
            Integer accommodationId,
            Pageable pageable);

    HelperSummaryResponse getHelperByEmpNo(String empNo);

    HelperCertificateResponse saveOrUpdateCertificate(String empNo, HelperCertificateRequest request);

    Map<String, String> uploadCertificateFile(MultipartFile file);
}

