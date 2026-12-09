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

    /** Sets (or corrects) the last travel date. The period is kept as history. */
    TravelDeductionAssignmentResponse endAssignment(Integer travelDeductionId, Long assignmentId,
                                                    java.time.LocalDate lastTravelDate);

    /** Deletes a period entered by mistake. */
    void removeAssignment(Integer travelDeductionId, Long assignmentId);

    List<TravelDeductionAssignmentResponse> getEmployeeHistory(String empNo);

    List<String> getAssignedEmpNos(Integer travelDeductionId);

    List<String> getAllAssignedEmpNos();
}
