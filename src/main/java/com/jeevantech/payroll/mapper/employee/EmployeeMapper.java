package com.jeevantech.payroll.mapper.employee;
import com.jeevantech.payroll.mapper.master.BankMapper;

import com.jeevantech.payroll.dto.request.employee.*;
import com.jeevantech.payroll.dto.response.employee.*;
import com.jeevantech.payroll.entity.employee.*;
import org.mapstruct.*;

import java.util.List;

/**
 * MapStruct mapper for Employee entities and DTOs.
 * Handles mapping between EmpMaster entity and various request/response DTOs.
 */
@Mapper(componentModel = "spring", 
        nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE,
        uses = {ContactMapper.class, BankMapper.class, EducationMapper.class, 
                ExperienceMapper.class, FamilyMapper.class, KycMapper.class,
                FitnessMapper.class, JobMapper.class, BenefitMapper.class})
public interface EmployeeMapper {

    // ==================== Entity to Response ====================
    
    @Mapping(target = "nationalityId", source = "nationality.lookupId")
    @Mapping(target = "nationality", source = "nationality.lookupValue")
    @Mapping(target = "motherTongueId", source = "motherTongue.lookupId")
    @Mapping(target = "motherTongue", source = "motherTongue.lookupValue")
    @Mapping(target = "religionId", source = "religionLookup.lookupId")
    @Mapping(target = "religion", source = "religionLookup.lookupValue")
    @Mapping(target = "jobDetail", source = "jobDetail")
    @Mapping(target = "fitnessDetail", source = "fitnessDetail")
    @Mapping(target = "benefitDetail", source = "benefitDetail")
    @Mapping(target = "contactDetails", source = "contactDetails")
    @Mapping(target = "bankDetails", source = "bankDetails")
    @Mapping(target = "educationDetails", source = "educationDetails")
    @Mapping(target = "experienceDetails", source = "experienceDetails")
    @Mapping(target = "familyDetails", source = "familyDetails")
    @Mapping(target = "kycDetails", source = "kycDetails")
    @Mapping(target = "contactDetail", ignore = true) // Set manually for primary
    @Mapping(target = "bankDetail", ignore = true) // Set manually for primary
    //@Mapping(target = "firstName", ignore = true)
    //@Mapping(target = "lastName", ignore = true)
    @Mapping(target = "genderId", ignore = true)
    @Mapping(target = "maritalStatusId", ignore = true)
    @Mapping(target = "roleIds", ignore = true)
    @Mapping(target = "isUser", expression = "java(employee.getUserId() != null)")
    EmployeeResponse toResponse(EmpMaster employee);

    // ==================== Entity to Summary Response ====================
    
    @Mapping(target = "department", source = "jobDetail.department.lookupValue")
    @Mapping(target = "designation", source = "jobDetail.designation.lookupValue")
    @Mapping(target = "dateOfJoining", source = "jobDetail.dateOfJoining")
    @Mapping(target = "branchId", source = "jobDetail.branch.branchId")
    @Mapping(target = "branchName", source = "jobDetail.branch.branchName")
    @Mapping(target = "branchCode", source = "jobDetail.branch.branchCode")
    @Mapping(target = "salaryCategoryName", source = "jobDetail.salaryCategory.categoryName")
    @Mapping(target = "email", ignore = true) // Set from primary contact
    @Mapping(target = "mobileNo", ignore = true) // Set from primary contact
    @Mapping(target = "reportingTo", ignore = true) // Set manually in EmployeeService
    @Mapping(target = "gradeSalary", ignore = true) // Set manually from EmpWorkGradeAssignment in EmployeeService
    @Mapping(target = "gradeAssigned", ignore = true) // Set manually from EmpWorkGradeAssignment in EmployeeService
    EmployeeSummaryResponse toSummaryResponse(EmpMaster employee);

    List<EmployeeSummaryResponse> toSummaryResponseList(List<EmpMaster> employees);

    // ==================== Request to Entity ====================
    
    @Mapping(target = "nationality", ignore = true) // Resolved via lookup
    @Mapping(target = "motherTongue", ignore = true) // Resolved via lookup
    @Mapping(target = "religionLookup", ignore = true) // Resolved via lookup
    @Mapping(target = "jobDetail", ignore = true) // Handled separately
    @Mapping(target = "fitnessDetail", ignore = true)
    @Mapping(target = "benefitDetail", ignore = true)
    @Mapping(target = "contactDetails", ignore = true)
    @Mapping(target = "bankDetails", ignore = true)
    @Mapping(target = "educationDetails", ignore = true)
    @Mapping(target = "experienceDetails", ignore = true)
    @Mapping(target = "familyDetails", ignore = true)
    @Mapping(target = "kycDetails", ignore = true)
    @Mapping(target = "roleIds", ignore = true)
    @Mapping(target = "roles", ignore = true)
    @Mapping(target = "userId", ignore = true)
    EmpMaster toEntity(CreateEmployeeRequest request);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "nationality", ignore = true)
    @Mapping(target = "motherTongue", ignore = true)
    @Mapping(target = "religionLookup", ignore = true)
    @Mapping(target = "roleIds", ignore = true)
    @Mapping(target = "roles", ignore = true)
    @Mapping(target = "userId", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    void updateEntityFromRequest(CreateEmployeeRequest request, @MappingTarget EmpMaster employee);
}

