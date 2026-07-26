package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.EmpWorkGradeAssignmentRequest;
import com.jeevantech.payroll.dto.response.employee.EmpWorkGradeAssignmentResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface EmpWorkGradeAssignmentService {
    EmpWorkGradeAssignmentResponse assignGrade(EmpWorkGradeAssignmentRequest request);
    EmpWorkGradeAssignmentResponse updateAssignment(Long id, EmpWorkGradeAssignmentRequest request);
    EmpWorkGradeAssignmentResponse getAssignmentById(Long id);
    void deleteAssignment(Long id);
    Page<EmpWorkGradeAssignmentResponse> searchAssignments(String searchTerm, Pageable pageable);
}
