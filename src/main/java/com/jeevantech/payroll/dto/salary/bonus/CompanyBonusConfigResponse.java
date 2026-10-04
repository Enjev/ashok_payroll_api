package com.jeevantech.payroll.dto.salary.bonus;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CompanyBonusConfigResponse {

    private Integer companyId;
    private String companyName;
    private Integer calculationYear;
    private String fromMonth;
    private String toMonth;
    private boolean configured;
    private List<String> monthNames;
}