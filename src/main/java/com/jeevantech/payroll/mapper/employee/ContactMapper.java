package com.jeevantech.payroll.mapper.employee;

import com.jeevantech.payroll.dto.request.employee.ContactDetailDTO;
import com.jeevantech.payroll.dto.response.employee.ContactResponse;
import com.jeevantech.payroll.entity.employee.EmpContactDetail;
import org.mapstruct.*;

import java.util.List;

/**
 * MapStruct mapper for Contact/Address entities and DTOs.
 */
@Mapper(componentModel = "spring",
        nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public interface ContactMapper {

    // ==================== Entity to Response ====================
    
    @Mapping(target = "currentState", source = "currentStateGeo.nodeName")
    @Mapping(target = "currentStateGeoId", source = "currentStateGeo.geoId")
    @Mapping(target = "district", source = "districtGeo.nodeName")
    @Mapping(target = "districtGeoId", source = "districtGeo.geoId")
    @Mapping(target = "country", source = "countryGeo.nodeName")
    @Mapping(target = "countryGeoId", source = "countryGeo.geoId")
    ContactResponse toResponse(EmpContactDetail entity);

    List<ContactResponse> toResponseList(List<EmpContactDetail> entities);

    // ==================== DTO to Entity ====================
    // Note: Audit fields (createdBy, etc.) are inherited from BaseAuditEntity
    // and handled by JPA auditing, not MapStruct
    
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "currentStateGeo", ignore = true) // Resolved via lookup
    @Mapping(target = "districtGeo", ignore = true)
    @Mapping(target = "countryGeo", ignore = true)
    EmpContactDetail toEntity(ContactDetailDTO dto);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "currentStateGeo", ignore = true)
    @Mapping(target = "districtGeo", ignore = true)
    @Mapping(target = "countryGeo", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    void updateEntityFromDto(ContactDetailDTO dto, @MappingTarget EmpContactDetail entity);
}

