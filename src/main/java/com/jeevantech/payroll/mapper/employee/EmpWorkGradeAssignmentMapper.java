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
    @Mapping(target = "additionalWorkGrades", ignore = true)
    @Mapping(target = "totalSalary", ignore = true)
    EmpWorkGradeAssignment toEntity(EmpWorkGradeAssignmentRequest request);

    @Mapping(source = "employee.empNo", target = "empNo")
    @Mapping(source = "employee.firstName", target = "empName")
    @Mapping(source = "workGrade.workGradeId", target = "workGradeId")
    @Mapping(source = "workGrade.grade", target = "gradeName")
    @Mapping(target = "additionalWorkGradeIds", ignore = true)
    @Mapping(target = "additionalGradeNames", ignore = true)
    EmpWorkGradeAssignmentResponse toResponse(EmpWorkGradeAssignment entity);

    @org.mapstruct.AfterMapping
    default void mapAdditionalGrades(EmpWorkGradeAssignment entity, @org.mapstruct.MappingTarget EmpWorkGradeAssignmentResponse response) {
        if (entity.getAdditionalWorkGrades() != null && !entity.getAdditionalWorkGrades().isEmpty()) {
            response.setAdditionalWorkGradeIds(entity.getAdditionalWorkGrades().stream()
                    .map(com.jeevantech.payroll.entity.master.MasterWorkGrade::getWorkGradeId)
                    .collect(java.util.stream.Collectors.toList()));
            response.setAdditionalGradeNames(entity.getAdditionalWorkGrades().stream()
                    .map(com.jeevantech.payroll.entity.master.MasterWorkGrade::getGrade)
                    .collect(java.util.stream.Collectors.toList()));
        }
    }

    List<EmpWorkGradeAssignmentResponse> toResponseList(List<EmpWorkGradeAssignment> entities);
}
