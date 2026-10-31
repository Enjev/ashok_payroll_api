package com.jeevantech.payroll.dto.response.master;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.jeevantech.payroll.entity.master.AboveCeilingBase;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * DTO for Benefits Norms Response
 * 
 * Includes:
 * - All benefits norms data fields
 * - Audit information (created_by, created_date_time, updated_by, updated_date_time)
 * - Status flag
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BenefitsNormsResponse {

    private Long id;

    private String benefitName;

    private BigDecimal minimumLimit;

    private BigDecimal ceilingLimit;

    private BigDecimal employeeContribution;

    private BigDecimal employerContribution;

    private BigDecimal employerEPS;

    private BigDecimal epfAdmin;

    private BigDecimal edli;

    private BigDecimal edliAdmin;

    private BigDecimal belowMinEmployee;

    private BigDecimal belowMinEmployer;

    private BigDecimal aboveCeilingEmployee;

    private BigDecimal aboveCeilingEmployer;

    private AboveCeilingBase aboveCeilingBase;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate effectiveFrom;

    /** Last day this version applies (the day before the next version starts); null while it is the latest. */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate effectiveTo;

    private Integer status;

    /**
     * Audit Fields
     */
    private String createdBy;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime createdDateTime;

    private String updatedBy;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime updatedDateTime;
}
