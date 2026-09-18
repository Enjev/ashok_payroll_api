package com.jeevantech.payroll.dto.salary.bonus;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BonusCalculationDetailResponse {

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

    private List<MonthEarning> monthlyEarnings;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MonthEarning {
        private int monthIndex; // 1 to 12
        private String monthName; // e.g. "2024-04"
        private BigDecimal amount;
        private BigDecimal workedDays;
    }
}
