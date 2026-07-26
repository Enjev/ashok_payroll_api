package com.jeevantech.payroll.mapper.employee;

import com.jeevantech.payroll.dto.request.employee.ExperienceDetailDTO;
import com.jeevantech.payroll.dto.response.employee.ExperienceResponse;
import com.jeevantech.payroll.entity.employee.EmpExperienceDetail;
import org.mapstruct.*;

import java.util.List;

/**
 * MapStruct mapper for Experience Detail entities and DTOs.
 */
@Mapper(componentModel = "spring",
        nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public interface ExperienceMapper {

    // ==================== Entity to Response ====================
    
    @Mapping(target = "designation", source = "designation.lookupValue")
    @Mapping(target = "designationId", source = "designation.lookupId")
    @Mapping(target = "company", source = "company.lookupValue")
    @Mapping(target = "companyId", source = "company.lookupId")
    ExperienceResponse toResponse(EmpExperienceDetail entity);

    List<ExperienceResponse> toResponseList(List<EmpExperienceDetail> entities);

    // ==================== DTO to Entity ====================
    
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "designation", ignore = true) // Resolved via lookup
    @Mapping(target = "company", ignore = true)
    EmpExperienceDetail toEntity(ExperienceDetailDTO dto);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "designation", ignore = true)
    @Mapping(target = "company", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    void updateEntityFromDto(ExperienceDetailDTO dto, @MappingTarget EmpExperienceDetail entity);
}

