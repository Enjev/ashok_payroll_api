package com.jeevantech.payroll.dto.request.leave;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.math.BigDecimal;

/** EL position carried over from the old system, as of the end of {@code asOfMonth}. */
@Data
public class ElOpeningRequest {

    @NotBlank
    @Pattern(regexp = "\\d{4}-(0[1-9]|1[0-2])", message = "asOfMonth must be YYYY-MM")
    private String asOfMonth;

    /** Cumulative days worked from joining up to the cut-over. */
    @NotNull @DecimalMin("0")
    private BigDecimal openingWorkedDays;

    /** The carry below 20 days. */
    @NotNull @DecimalMin("0")
    private BigDecimal openingRemainingDays;

    /** Whole EL days available at the cut-over. */
    @NotNull @DecimalMin("0")
    private BigDecimal openingElBalance;

    private String remarks;
}
