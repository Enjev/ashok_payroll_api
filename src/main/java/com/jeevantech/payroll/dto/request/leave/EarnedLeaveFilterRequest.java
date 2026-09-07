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
    private Integer departmentId;
    private Integer categoryId;
    private String eligibilityStatus; // ALL, ELIGIBLE (>=240), INELIGIBLE (<240)
    
    @Builder.Default
    private Integer page = 0;
    
    @Builder.Default
    private Integer size = 10;
}
