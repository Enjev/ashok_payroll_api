package com.jeevantech.payroll.dto.response.master;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CommonLookupResponse {
    private Integer lookupId;
    private String categoryCode;
    private String lookupValue;
    private Boolean isActive;
    private Integer salaryType;
    private String salaryTypeLabel;
}

