package com.jeevantech.payroll.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PersonalFileReportResponse {
    private String downloadUrl;
    private LocalDateTime generatedAt;
    private boolean regenerated;
    /**
     * Data gaps that will show up as blanks on the printed forms — e.g. no heir flagged,
     * so the nomination forms print empty. Surfaced so HR learns about it at generation
     * time instead of after printing. Empty, never null, for a report with no gaps.
     */
    private List<String> warnings;
}
