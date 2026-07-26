package com.jeevantech.payroll.dto.request.employee;

import lombok.Data;
import java.time.LocalDate;
import java.util.List;

@Data
public class PromotionRequestDTO {
    private String empNo;
    private LocalDate effectiveDate;
    private String promotionType;
    private Integer newDepartment;
    private Integer newDesignation;
    private Integer newDivision;
    private Integer newSalaryCategory;
    private List<String> newReportingManager;
}
