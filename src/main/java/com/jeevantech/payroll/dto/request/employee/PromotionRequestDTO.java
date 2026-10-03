package com.jeevantech.payroll.dto.request.employee;

import lombok.Data;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;

@Data
public class PromotionRequestDTO {
    @NotBlank(message = "Employee number is required")
    private String empNo;

    @NotNull(message = "Effective date is required")
    private LocalDate effectiveDate;

    @NotBlank(message = "Promotion type is required")
    private String promotionType;

    private Integer newDepartment;
    private Integer newDesignation;
    private Integer newDivision;
    private Integer newSalaryCategory;
    private List<String> newReportingManager;
}
