package com.jeevantech.payroll.mapper.employee;

import com.jeevantech.payroll.dto.request.employee.BenefitDetailDTO;
import com.jeevantech.payroll.dto.response.employee.BenefitResponse;
import com.jeevantech.payroll.entity.employee.EmpBenefitDetail;
import org.mapstruct.*;

/**
 * MapStruct mapper for Benefit Detail entities and DTOs.
 */
@Mapper(componentModel = "spring",
        nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public interface BenefitMapper {

    // ==================== Entity to Response ====================
    
    BenefitResponse toResponse(EmpBenefitDetail entity);

    // ==================== DTO to Entity ====================
    
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    EmpBenefitDetail toEntity(BenefitDetailDTO dto);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    void updateEntityFromDto(BenefitDetailDTO dto, @MappingTarget EmpBenefitDetail entity);
}

