package com.jeevantech.payroll.dto.salary.bonus;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BonusCalculationResponse {

    private Long id;
    private String empNo;
    private String empName;
    private String dateOfJoining;
    private String department;
    private String designation;
    private String branchName;
    private String companyName;
    private Integer companyId;
    private String salaryCategoryName;
    private Integer calculationYear;
    private String fromMonth;
    private String toMonth;

    private BigDecimal openingEarningSalary;
    private BigDecimal totalEarningSalary;
    private BigDecimal totalWorkedDays;
    private BigDecimal bonusPercentage;
    private BigDecimal exGratiaPercentage;
    private BigDecimal bonusAmount;
    private BigDecimal exGratiaAmount;
    private BigDecimal paidAmount;

    private String status;
    private Boolean isPaid;
    private LocalDateTime calculationDate;
    private Boolean isManuallyEdited;
    private String remarks;

    /** True when this employee joined after the opening month, so no opening salary can be added for anyone. */
    private Boolean openingNotAllowed;
    private String openingNotAllowedReason;
}
