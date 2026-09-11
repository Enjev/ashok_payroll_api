package com.jeevantech.payroll.dto.request.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Encapsulates the multi-parameter criteria used for employee searches.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeSearchCriteria {
    private String searchTerm;
    private Integer departmentId;
    private Integer designationId;
    private Integer branchId;
    private Integer divisionId;
    private Integer categoryId;
    private String gender;
    private String status;
    private Integer countryId;
    private Integer stateId;
    private Integer districtId;
    private Integer accommodationId;
    private Integer shiftId;
    private Boolean unassignedSalaryOnly;
    private Boolean assignedSalaryOnly;
    private Boolean unassignedGradeOnly;
    private Boolean unassignedShiftOnly;
    private Boolean unassignedTravelDeductionOnly;
    private Integer unassignedTravelDeductionRuleId;
}
