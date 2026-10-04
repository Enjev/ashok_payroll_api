package com.jeevantech.payroll.dto.salary.overtime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OvertimeDeleteRequest {
    private List<Long> ids;
    private List<String> empNos;
    private Integer companyId;
    private Integer calculationYear;
    private Integer calculationMonth;
}