package com.jeevantech.payroll.dto.recruitment;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class JobOfferResponseDTO {
    private Long id;
    private Long applicationId;
    private BigDecimal offeredSalary;
    private LocalDate joiningDate;

    // FK lookup fields — returns both id and display value
    private Integer designationId;
    private String designationValue;
    private Integer divisionId;
    private String divisionValue;
    private Integer departmentId;
    private String departmentValue;
    private Integer categoryId;
    private String categoryValue;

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

    private String status;
    private String offerLetterUrl;
    private LocalDateTime createdDateTime;
}
