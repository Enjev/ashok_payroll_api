package com.jeevantech.payroll.mapper.master;

import com.jeevantech.payroll.dto.request.master.*;
import com.jeevantech.payroll.dto.response.master.*;
import com.jeevantech.payroll.entity.master.*;
import org.mapstruct.*;

import java.util.List;

/**
 * MapStruct mapper for Master Data entities and DTOs.
 * Note: Audit fields are inherited from BaseAuditEntity and handled by JPA auditing.
 */
@Mapper(componentModel = "spring",
        nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public interface MasterDataMapper {

    // ==================== Company ====================
    
    CompanyResponse toCompanyResponse(MasterCompany entity);
    List<CompanyResponse> toCompanyResponseList(List<MasterCompany> entities);

    @Mapping(target = "companyId", ignore = true)
    MasterCompany toCompanyEntity(CompanyRequest request);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    void updateCompanyFromRequest(CompanyRequest request, @MappingTarget MasterCompany entity);

    // ==================== Branch ====================
    
    @Mapping(target = "companyId", source = "company.companyId")
    @Mapping(target = "companyCode", source = "company.companyCode")
    @Mapping(target = "companyName", source = "company.companyName")
    @Mapping(target = "geoId", source = "geoLocation.geoId")
    @Mapping(target = "geoLocationName", source = "geoLocation.nodeName")
    BranchResponse toBranchResponse(MasterBranch entity);
    
    List<BranchResponse> toBranchResponseList(List<MasterBranch> entities);

    @Mapping(target = "branchId", ignore = true)
    @Mapping(target = "company", ignore = true)
    @Mapping(target = "geoLocation", ignore = true)
    MasterBranch toBranchEntity(BranchRequest request);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "company", ignore = true)
    @Mapping(target = "geoLocation", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    void updateBranchFromRequest(BranchRequest request, @MappingTarget MasterBranch entity);

    // ==================== Shift ====================
    
    @Mapping(target = "shiftId", source = "shiftId")
    ShiftMasterResponse toShiftResponse(MasterShift entity);
    
    List<ShiftMasterResponse> toShiftResponseList(List<MasterShift> entities);

    @Mapping(target = "shiftId", ignore = true)
    @Mapping(target = "inPunchTime", ignore = true)
    @Mapping(target = "graceInTime", ignore = true)
    @Mapping(target = "outPunchTime", ignore = true)
    @Mapping(target = "graceOutTime", ignore = true)
    @Mapping(target = "shiftInMinutes", ignore = true)
    @Mapping(target = "status", ignore = true)
    MasterShift toShiftEntity(ShiftMasterRequest request);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    void updateShiftFromRequest(ShiftMasterRequest request, @MappingTarget MasterShift entity);

    // ==================== Job Detail ====================
    JobDetailResponse toJobDetailResponse(MasterJobDetail entity);
    List<JobDetailResponse> toJobDetailResponseList(List<MasterJobDetail> entities);

    @Mapping(target = "jobDetailId", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    MasterJobDetail toJobDetailEntity(JobDetailRequest request);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    @Mapping(target = "jobDetailId", ignore = true)
    void updateJobDetailFromRequest(JobDetailRequest request, @MappingTarget MasterJobDetail entity);

    // ==================== Work Grade ====================
    @Mapping(target = "divisionName", source = "division.lookupValue")
    @Mapping(target = "departmentName", source = "department.lookupValue")
    @Mapping(target = "workCapacityName", source = "workCapacity.capacityName")
    @Mapping(target = "jobDetailName", source = "jobDetail.jobDetailName")
    WorkGradeResponse toWorkGradeResponse(MasterWorkGrade entity);
    List<WorkGradeResponse> toWorkGradeResponseList(List<MasterWorkGrade> entities);

    @Mapping(target = "workGradeId", ignore = true)
    @Mapping(target = "division", ignore = true)
    @Mapping(target = "department", ignore = true)
    @Mapping(target = "workCapacity", ignore = true)
    @Mapping(target = "jobDetail", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    MasterWorkGrade toWorkGradeEntity(WorkGradeRequest request);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    @Mapping(target = "division", ignore = true)
    @Mapping(target = "department", ignore = true)
    @Mapping(target = "workCapacity", ignore = true)
    @Mapping(target = "jobDetail", ignore = true)
    @Mapping(target = "workGradeId", ignore = true)
    void updateWorkGradeFromRequest(WorkGradeRequest request, @MappingTarget MasterWorkGrade entity);

    // ==================== Machine ====================
    @Mapping(target = "divisionName", source = "division.lookupValue")
    @Mapping(target = "departmentName", source = "department.lookupValue")
    MachineResponse toMachineResponse(MasterMachine entity);
    
    List<MachineResponse> toMachineResponseList(List<MasterMachine> entities);

    @Mapping(target = "machineId", ignore = true)
    @Mapping(target = "division", ignore = true)
    @Mapping(target = "department", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    MasterMachine toMachineEntity(MachineRequest request);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    @Mapping(target = "division", ignore = true)
    @Mapping(target = "department", ignore = true)
    @Mapping(target = "machineId", ignore = true)
    void updateMachineFromRequest(MachineRequest request, @MappingTarget MasterMachine entity);
}
