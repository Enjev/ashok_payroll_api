package com.jeevantech.payroll.dto.recruitment;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonSetter;

@Data
public class JobOfferRequestDTO {
    private BigDecimal offeredSalary;
    private LocalDate joiningDate;

    // FK IDs referencing master_common_lookup
    private Integer designationId;
    private Integer divisionId;
    private Integer departmentId;
    private Integer categoryId;

    private Boolean pf;
    private String pfDetails;
    private Boolean esi;
    private String esiDetails;
    private BigDecimal voluntaryPfPercentage;
    private Boolean travel;
    private String travelDetails;
    private Boolean food;
    private String foodDetails;
    private Boolean residence;
    private String residenceDetails;
    private Boolean bonus;
    private String bonusDetails;
    private Boolean gratuity;
    private String gratuityDetails;
    private Boolean earnedLeave;
    private String earnedLeaveDetails;
    private Boolean casualLeave;
    private String casualLeaveDetails;
    private Boolean insurance;
    private String insuranceDetails;

    private String offerLetterUrl;
    private String status; // Optional for updates

    @JsonSetter("offeredSalary")
    public void setOfferedSalaryFromValue(Object value) {
        this.offeredSalary = parseBigDecimal(value);
    }

    @JsonSetter("voluntaryPfPercentage")
    public void setVoluntaryPfPercentageFromValue(Object value) {
        this.voluntaryPfPercentage = parseBigDecimal(value);
    }

    private BigDecimal parseBigDecimal(Object value) {
        if (value == null) return null;
        if (value instanceof BigDecimal bd) return bd;
        if (value instanceof Number num) return new BigDecimal(num.toString());
        String str = value.toString().replaceAll("[^0-9.]", "");
        return str.isEmpty() ? null : new BigDecimal(str);
    }
}
