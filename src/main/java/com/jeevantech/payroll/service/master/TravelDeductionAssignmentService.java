package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.employee.TravelDeductionAssignmentRequest;
import com.jeevantech.payroll.dto.response.employee.TravelDeductionAssignmentResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface TravelDeductionAssignmentService {

    List<TravelDeductionAssignmentResponse> assignEmployees(
            Integer travelDeductionId,
            TravelDeductionAssignmentRequest request);

    Page<TravelDeductionAssignmentResponse> getAssignments(
            Integer travelDeductionId,
            String searchTerm,
            Integer departmentId,
            Integer branchId,
            String status,
            Pageable pageable);

    void removeAssignment(Integer travelDeductionId, Long assignmentId);

    List<String> getAssignedEmpNos(Integer travelDeductionId);

    List<String> getAllAssignedEmpNos();
}
