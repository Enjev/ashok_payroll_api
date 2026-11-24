package com.jeevantech.payroll.dto.request.leave;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * Grant EL for a pay month: it goes on that month's payslip as an encashment. One request can cover
 * several employees; leave {@code days} empty to grant each employee's full available balance.
 */
@Data
public class ElGrantRequest {

    @NotEmpty
    private List<String> empNos;

    @NotBlank
    @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])", message = "payMonth must be YYYY-MM")
    private String payMonth;

    /** Days to pay out; null means "the full available balance" for each employee. */
    @DecimalMin(value = "0", inclusive = false)
    private BigDecimal days;

    /** Per-day rate override; null uses the employee's current salary rate. */
    @DecimalMin("0")
    private BigDecimal ratePerDay;

    /** PAYSLIP (default) pays it on the month's payslip; SEPARATE pays it through Payment Distribution. */
    @Pattern(regexp = "PAYSLIP|SEPARATE", message = "paymentMode must be PAYSLIP or SEPARATE")
    private String paymentMode;

    private String remarks;
}
