package com.jeevantech.payroll.mapper.employee;

import com.jeevantech.payroll.dto.request.employee.EducationDetailDTO;
import com.jeevantech.payroll.dto.response.employee.EducationResponse;
import com.jeevantech.payroll.entity.employee.EmpEducationDetail;
import org.mapstruct.*;

import java.util.List;

/**
 * MapStruct mapper for Education Detail entities and DTOs.
 */
@Mapper(componentModel = "spring",
        nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public interface EducationMapper {

    // ==================== Entity to Response ====================
    
    @Mapping(target = "qualification", source = "qualification.lookupValue")
    @Mapping(target = "qualificationId", source = "qualification.lookupId")
    @Mapping(target = "department", source = "collegeDepartment.lookupValue")
    @Mapping(target = "departmentId", source = "collegeDepartment.lookupId")
    @Mapping(target = "universityBoard", source = "universityBoard.nodeName")
    @Mapping(target = "universityBoardId", source = "universityBoard.eduNodeId")
    @Mapping(target = "institute", source = "institute.nodeName")
    @Mapping(target = "instituteNodeId", source = "institute.eduNodeId")
    EducationResponse toResponse(EmpEducationDetail entity);

    List<EducationResponse> toResponseList(List<EmpEducationDetail> entities);

    // ==================== DTO to Entity ====================
    
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "qualification", ignore = true) // Resolved via lookup
    @Mapping(target = "collegeDepartment", ignore = true)
    @Mapping(target = "universityBoard", ignore = true)
    @Mapping(target = "institute", ignore = true)
    EmpEducationDetail toEntity(EducationDetailDTO dto);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "qualification", ignore = true)
    @Mapping(target = "collegeDepartment", ignore = true)
    @Mapping(target = "universityBoard", ignore = true)
    @Mapping(target = "institute", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    void updateEntityFromDto(EducationDetailDTO dto, @MappingTarget EmpEducationDetail entity);
}

