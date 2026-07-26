package com.jeevantech.payroll.mapper.employee;

import com.jeevantech.payroll.dto.request.employee.EmpWorkGradeAssignmentRequest;
import com.jeevantech.payroll.dto.response.employee.EmpWorkGradeAssignmentResponse;
import com.jeevantech.payroll.entity.employee.EmpWorkGradeAssignment;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring", unmappedTargetPolicy = org.mapstruct.ReportingPolicy.IGNORE)
public interface EmpWorkGradeAssignmentMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "workGrade", ignore = true)
    @Mapping(target = "additionalWorkGrade", ignore = true)
    @Mapping(target = "totalSalary", ignore = true)
    EmpWorkGradeAssignment toEntity(EmpWorkGradeAssignmentRequest request);

    @Mapping(source = "employee.empNo", target = "empNo")
    @Mapping(source = "employee.firstName", target = "empName")
    @Mapping(source = "workGrade.workGradeId", target = "workGradeId")
    @Mapping(source = "workGrade.grade", target = "gradeName")
    @Mapping(source = "additionalWorkGrade.workGradeId", target = "additionalWorkGradeId")
    @Mapping(source = "additionalWorkGrade.grade", target = "additionalGradeName")
    EmpWorkGradeAssignmentResponse toResponse(EmpWorkGradeAssignment entity);

    List<EmpWorkGradeAssignmentResponse> toResponseList(List<EmpWorkGradeAssignment> entities);
}
