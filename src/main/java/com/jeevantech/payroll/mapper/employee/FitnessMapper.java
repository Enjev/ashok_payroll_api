package com.jeevantech.payroll.mapper.employee;

import com.jeevantech.payroll.dto.request.employee.FitnessDetailDTO;
import com.jeevantech.payroll.dto.response.employee.FitnessResponse;
import com.jeevantech.payroll.entity.employee.EmpFitnessDetail;
import org.mapstruct.*;

/**
 * MapStruct mapper for Fitness Detail entities and DTOs.
 */
@Mapper(componentModel = "spring",
        nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public interface FitnessMapper {

    // ==================== Entity to Response ====================
    
    @Mapping(target = "bloodGroup", source = "bloodGroup.lookupValue")
    @Mapping(target = "bloodGroupId", source = "bloodGroup.lookupId")
    @Mapping(target = "handicapCategory", source = "handicapCategory.lookupValue")
    @Mapping(target = "handicapCatId", source = "handicapCategory.lookupId")
    FitnessResponse toResponse(EmpFitnessDetail entity);

    // ==================== DTO to Entity ====================
    
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "bloodGroup", ignore = true) // Resolved via lookup
    @Mapping(target = "handicapCategory", ignore = true)
    EmpFitnessDetail toEntity(FitnessDetailDTO dto);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "bloodGroup", ignore = true)
    @Mapping(target = "handicapCategory", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    void updateEntityFromDto(FitnessDetailDTO dto, @MappingTarget EmpFitnessDetail entity);
}

