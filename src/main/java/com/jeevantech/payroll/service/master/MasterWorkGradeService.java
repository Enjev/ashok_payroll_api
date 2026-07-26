package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.WorkGradeRequest;
import com.jeevantech.payroll.dto.response.master.WorkGradeResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface MasterWorkGradeService {
    WorkGradeResponse createWorkGrade(WorkGradeRequest request);
    WorkGradeResponse updateWorkGrade(Integer id, WorkGradeRequest request);
    WorkGradeResponse getWorkGradeById(Integer id);
    void deleteWorkGrade(Integer id);
    Page<WorkGradeResponse> searchWorkGrades(String searchTerm, Pageable pageable);
    List<WorkGradeResponse> getActiveWorkGrades();
}
