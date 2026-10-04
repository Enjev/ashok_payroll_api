package com.jeevantech.payroll.dto.response.leave;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EarnedLeaveSummaryResponse {
    private Long id;
    private String empNo;
    private String empName;
    private String email;
    private String phone;
    private String department;
    private Integer departmentId;
    private String designation;
    private Integer designationId;
    private String branch;
    private Integer branchId;
    private String category;
    private Integer categoryId;
    private LocalDate dateOfJoining;
    
    private Integer calculationYear;
    private BigDecimal totalWorkingDays;
    private BigDecimal remainingDays;
    private BigDecimal openingRemainingDays;
    private BigDecimal calendarYearWorkingDays;
    private Integer eligibleMonthsCount;
    private BigDecimal totalEligibleDays;
    private BigDecimal elDays;
    private BigDecimal elAvailableDays;
    private BigDecimal elTakenDays;
    private BigDecimal elPaidDays;
    private BigDecimal elBalanceDays;
    private BigDecimal salaryRate;
    private BigDecimal elPaidAmount;
    
        private Boolean isEligible; // totalWorkingDays >= 240
    private Boolean isManuallyEdited;
    private Boolean isPaid;
    private LocalDateTime calculationDate;
    private String remarks;
}
