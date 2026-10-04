package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.WorkerPromotionActionDTO;
import com.jeevantech.payroll.dto.request.employee.WorkerPromotionRequestDTO;
import com.jeevantech.payroll.dto.response.employee.WorkerPromotionAnalyticsDTO;
import com.jeevantech.payroll.dto.response.employee.WorkerPromotionResponseDTO;
import com.jeevantech.payroll.dto.response.employee.WorkerPromotionSummaryDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Set;

public interface WorkerGradePromotionService {

    WorkerPromotionAnalyticsDTO getWorkerAnalytics(String empNo);

    WorkerPromotionResponseDTO createPromotionRequest(WorkerPromotionRequestDTO request, String currentUserEmpNo);

    WorkerPromotionResponseDTO processApproval(Long id, WorkerPromotionActionDTO action, String currentUserEmpNo, Set<String> roles);

    WorkerPromotionResponseDTO getPromotionById(Long id);

    Page<WorkerPromotionResponseDTO> searchPromotions(String search, String status, Integer level, Integer branchId, Integer departmentId, Integer divisionId, Pageable pageable);

    WorkerPromotionSummaryDTO getSummaryCounts();
}
