package com.jeevantech.payroll.dto.response.employee;

import lombok.Data;
import java.time.LocalDate;

@Data
public class PromotionResponseDTO {
    private Integer id;
    private String empNo;
    private LocalDate effectiveDate;
    private String promotionType;
    private String status;
    private String oldDepartmentName;
    private String newDepartmentName;
    private String oldDesignationName;
    private String newDesignationName;
    private String oldDivisionName;
    private String newDivisionName;
    private String oldSalaryCategoryName;
    private String newSalaryCategoryName;
    private String createdAt;
}
