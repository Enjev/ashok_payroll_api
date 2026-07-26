package com.jeevantech.payroll.mapper.employee;

import com.jeevantech.payroll.dto.request.employee.JobDetailDTO;
import com.jeevantech.payroll.dto.response.employee.JobResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpReportingManager;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import org.mapstruct.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * MapStruct mapper for Job Detail entities and DTOs.
 */
@Mapper(componentModel = "spring", nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public interface JobMapper {

    // ==================== Entity to Response ====================

    @Mapping(target = "category", source = "category.lookupValue")
    @Mapping(target = "categoryId", source = "category.lookupId")
    @Mapping(target = "division", source = "division.lookupValue")
    @Mapping(target = "divisionId", source = "division.lookupId")
    @Mapping(target = "department", source = "department.lookupValue")
    @Mapping(target = "departmentId", source = "department.lookupId")
    @Mapping(target = "designation", source = "designation.lookupValue")
    @Mapping(target = "designationId", source = "designation.lookupId")
    @Mapping(target = "reportsTo", expression = "java(getManagerAtPriority(entity.getReportingManagers(), 1))")
    @Mapping(target = "reportsToEmpNo", expression = "java(getManagerEmpNoAtPriority(entity.getReportingManagers(), 1))")
    @Mapping(target = "reportsTo2", expression = "java(getManagerAtPriority(entity.getReportingManagers(), 2))")
    @Mapping(target = "reportsToEmpNo2", expression = "java(getManagerEmpNoAtPriority(entity.getReportingManagers(), 2))")
    @Mapping(target = "reportsTo3", expression = "java(getManagerAtPriority(entity.getReportingManagers(), 3))")
    @Mapping(target = "reportsToEmpNo3", expression = "java(getManagerEmpNoAtPriority(entity.getReportingManagers(), 3))")
    @Mapping(target = "reportsTo4", expression = "java(getManagerAtPriority(entity.getReportingManagers(), 4))")
    @Mapping(target = "reportsToEmpNo4", expression = "java(getManagerEmpNoAtPriority(entity.getReportingManagers(), 4))")
    @Mapping(target = "reportsTo5", expression = "java(getManagerAtPriority(entity.getReportingManagers(), 5))")
    @Mapping(target = "reportsToEmpNo5", expression = "java(getManagerEmpNoAtPriority(entity.getReportingManagers(), 5))")
    @Mapping(target = "branchId", source = "branch.branchId")
    @Mapping(target = "branchName", source = "branch.branchName")
    @Mapping(target = "branchCode", source = "branch.branchCode")
    @Mapping(target = "salaryCategoryId", source = "salaryCategory.id")
    @Mapping(target = "salaryCategoryName", source = "salaryCategory.categoryName")
    @Mapping(target = "accommodationId", source = "accommodation.lookupId")
    @Mapping(target = "accommodationName", source = "accommodation.lookupValue")
    // weekOffDay is now a String
    @Mapping(target = "weekOffDayId", ignore = true)
    @Mapping(target = "weekOffDayLabel", source = "weekOffDay")
    @Mapping(target = "weekOffDays", expression = "java(splitWeekOffLookup(entity.getWeekOffDay()))")
    @Mapping(target = "reportingManagers", source = "reportingManagers")
    JobResponse toResponse(EmpJobDetail entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "category", ignore = true) // Resolved via lookup
    @Mapping(target = "division", ignore = true)
    @Mapping(target = "department", ignore = true)
    @Mapping(target = "designation", ignore = true)
    @Mapping(target = "branch", ignore = true)
    @Mapping(target = "salaryCategory", ignore = true)
    @Mapping(target = "accommodation", ignore = true)
    @Mapping(target = "reportingManagers", ignore = true)
    @Mapping(target = "weekOffDay", ignore = true) // Resolved via weekOffDayId in EmployeeJobService
    EmpJobDetail toEntity(JobDetailDTO dto);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "employee", ignore = true)
    @Mapping(target = "category", ignore = true)
    @Mapping(target = "division", ignore = true)
    @Mapping(target = "department", ignore = true)
    @Mapping(target = "designation", ignore = true)
    @Mapping(target = "branch", ignore = true)
    @Mapping(target = "salaryCategory", ignore = true)
    @Mapping(target = "accommodation", ignore = true)
    @Mapping(target = "reportingManagers", ignore = true)
    @Mapping(target = "weekOffDay", ignore = true) // Resolved via weekOffDayId in EmployeeJobService
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdDateTime", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "updatedDateTime", ignore = true)
    void updateEntityFromDto(JobDetailDTO dto, @MappingTarget EmpJobDetail entity);

    default List<JobResponse.ManagerInfo> mapToManagerList(List<EmpReportingManager> reportingManagers) {
        if (reportingManagers == null) return null;
        return reportingManagers.stream()
                .map(rm -> JobResponse.ManagerInfo.builder()
                        .empNo(rm.getManager().getEmpNo())
                        .empName(rm.getManager().getEmpName())
                        .priority(rm.getPriority())
                        .build())
                .collect(Collectors.toList());
    }

    default String getManagerAtPriority(List<EmpReportingManager> list, int priority) {
        if (list == null) return null;
        return list.stream()
                .filter(rm -> rm.getPriority() == priority)
                .findFirst()
                .map(rm -> rm.getManager().getEmpName())
                .orElse(null);
    }

    default String getManagerEmpNoAtPriority(List<EmpReportingManager> list, int priority) {
        if (list == null) return null;
        return list.stream()
                .filter(rm -> rm.getPriority() == priority)
                .findFirst()
                .map(rm -> rm.getManager().getEmpNo())
                .orElse(null);
    }

    /**
     * Splits the lookupValue of a WEEK_OFF lookup entry into a list of day names.
     * e.g. lookup.lookupValue = "SATURDAY,SUNDAY" → ["SATURDAY", "SUNDAY"]
     */
    default List<String> splitWeekOffLookup(String weekOffDay) {
        if (weekOffDay == null || weekOffDay.isBlank()) {
            return new ArrayList<>();
        }
        return Arrays.asList(weekOffDay.split(","));
    }
}
