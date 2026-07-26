package com.jeevantech.payroll.mapper.master;

import com.jeevantech.payroll.dto.request.employee.BankDetailDTO;
import com.jeevantech.payroll.dto.response.employee.BankResponse;
import com.jeevantech.payroll.entity.employee.EmpBankDetail;
import org.mapstruct.*;

import java.util.List;

/**
 * MapStruct mapper for Bank Detail entities and DTOs.
 */
@Mapper(componentModel = "spring", nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public interface BankMapper {

    // ==================== Entity to Response ====================

    @Mapping(target = "branchId", ignore = true)
    @Mapping(target = "bankName", source = "bank.bankName")
    @Mapping(target = "branchName", source = "branchName")
    @Mapping(target = "ifscCode", source = "ifscCode")
    BankResponse toResponse(EmpBankDetail entity);

    List<BankResponse> toResponseList(List<EmpBankDetail> entities);

    // ==================== DTO to Entity ====================

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "bank", ignore = true)
    @Mapping(target = "bankId", source = "bankId")
    EmpBankDetail toEntity(BankDetailDTO dto);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "bank", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    @Mapping(target = "bankId", source = "bankId")
    void updateEntityFromDto(BankDetailDTO dto, @MappingTarget EmpBankDetail entity);
}
