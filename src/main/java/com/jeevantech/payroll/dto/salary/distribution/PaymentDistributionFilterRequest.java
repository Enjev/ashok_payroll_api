package com.jeevantech.payroll.dto.salary.distribution;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentDistributionFilterRequest {
    private String earningsType;
    private String earningPeriod;
    private Integer branchId;
    private Integer divisionId;
    private Integer departmentId;
    private Integer designationId;
    private Integer salaryCategoryId;
    private String gender;
    private Integer accommodationId;
    private Long companyId;
    private String searchTerm;
    private LocalDate paidDate;
    private Integer page;
    private Integer size;
}
