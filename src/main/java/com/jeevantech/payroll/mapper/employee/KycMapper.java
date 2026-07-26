package com.jeevantech.payroll.mapper.employee;

import com.jeevantech.payroll.dto.request.employee.KycDetailDTO;
import com.jeevantech.payroll.dto.response.employee.KycResponse;
import com.jeevantech.payroll.entity.employee.EmpKycDetail;
import org.mapstruct.*;

import java.util.List;

/**
 * MapStruct mapper for KYC Detail entities and DTOs.
 */
@Mapper(componentModel = "spring",
        nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public interface KycMapper {

    // ==================== Entity to Response ====================
    
    @Mapping(target = "kycType", source = "kycType.lookupValue")
    @Mapping(target = "kycTypeId", source = "kycType.lookupId")
    KycResponse toResponse(EmpKycDetail entity);

    List<KycResponse> toResponseList(List<EmpKycDetail> entities);

    // ==================== DTO to Entity ====================
    
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "kycType", ignore = true) // Resolved via lookup
    EmpKycDetail toEntity(KycDetailDTO dto);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "kycType", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    void updateEntityFromDto(KycDetailDTO dto, @MappingTarget EmpKycDetail entity);
}

