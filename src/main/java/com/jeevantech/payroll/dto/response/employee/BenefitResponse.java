package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BenefitResponse {
    private Boolean isPf;
    private Boolean isEsi;
    private java.time.LocalDate pfEffectiveFrom;
    private java.time.LocalDate pfEffectiveTo;
    private java.time.LocalDate esiEffectiveFrom;
    private java.time.LocalDate esiEffectiveTo;
    private BigDecimal volPfPct;
    private Boolean isTravel;
    private Boolean isFood;
    private Boolean isResidence;
    private String pfNo;
    private String uanNo;
    private String esiNo;
    private String uhIdNo;
}

