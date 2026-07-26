package com.jeevantech.payroll.mapper.employee;

import com.jeevantech.payroll.dto.request.employee.FamilyDetailDTO;
import com.jeevantech.payroll.dto.response.employee.FamilyResponse;
import com.jeevantech.payroll.entity.employee.EmpFamilyDetail;
import org.mapstruct.*;

import java.util.List;

/**
 * MapStruct mapper for Family Detail entities and DTOs.
 */
@Mapper(componentModel = "spring",
        nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public interface FamilyMapper {

    // ==================== Entity to Response ====================
    
    @Mapping(target = "relationType", source = "relationType.lookupValue")
    @Mapping(target = "relationTypeId", source = "relationType.lookupId")
    FamilyResponse toResponse(EmpFamilyDetail entity);

    List<FamilyResponse> toResponseList(List<EmpFamilyDetail> entities);

    // ==================== DTO to Entity ====================
    
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "relationType", ignore = true) // Resolved via lookup
    EmpFamilyDetail toEntity(FamilyDetailDTO dto);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "relationType", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    void updateEntityFromDto(FamilyDetailDTO dto, @MappingTarget EmpFamilyDetail entity);
}

