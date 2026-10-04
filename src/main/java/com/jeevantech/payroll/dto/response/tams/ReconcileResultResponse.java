package com.jeevantech.payroll.dto.response.tams;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Strongly typed response for punch reconciliation operations (M-10).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReconcileResultResponse {
    private int reconciledCount;
}
