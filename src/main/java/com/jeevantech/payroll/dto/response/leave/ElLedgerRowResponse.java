package com.jeevantech.payroll.dto.response.leave;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/** The month-by-month EL record for one employee. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ElLedgerRowResponse {
    private Integer year;
    private Integer month;
    private String monthName;
    private BigDecimal openingCumWorkedDays;
    private BigDecimal monthWorkedDays;
    private BigDecimal closingCumWorkedDays;
    private BigDecimal openingRemainingDays;
    private BigDecimal earnedElDays;
    private BigDecimal closingRemainingDays;
    private BigDecimal openingBalance;
    private BigDecimal encashedDays;
    private BigDecimal closingBalance;
    private boolean eligible;
    private boolean becameEligible;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class History {
        private ElSummaryResponse summary;
        private List<ElLedgerRowResponse> months;
    }
}
