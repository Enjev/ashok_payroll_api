package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FamilyResponse {
    private String relationName;
    private String relationType;
    private LocalDate dob;
    private Boolean heirshipStatus;
    private BigDecimal heirshipPct;
    private String occupation;
    private String mobileNo;
    private String uhIdNo;

    // ID fields for prefilling dropdowns
    private Integer relationTypeId;
}
