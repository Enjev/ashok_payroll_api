package com.jeevantech.payroll.dto.request.leave;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EarnedLeaveFilterRequest {
    private Integer year;
    private String searchTerm;
    private Integer branchId;
    private Integer divisionId;
    private Integer departmentId;
    private Integer designationId;
    private Integer categoryId;
    private Integer salaryCategoryId;
    private String gender;
    private Integer accommodationId;
    private String eligibilityStatus; // ALL, ELIGIBLE (>=240), INELIGIBLE (<240)
    /** YYYY-MM: show each employee's grant for this pay month. Defaults to the current month. */
    private String payMonth;
    
    @Builder.Default
    private Integer page = 0;
    
    @Builder.Default
    private Integer size = 10;

    public Integer getEffectiveCategoryId() {
        return categoryId != null ? categoryId : salaryCategoryId;
    }
}
