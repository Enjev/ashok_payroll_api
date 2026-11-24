package com.jeevantech.payroll.dto.response.leave;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** Outcome of an opening-values Excel import. Bad rows are reported, never abort the good ones. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ElOpeningImportResult {
    private int imported;
    private int failed;
    /** One line per rejected row, e.g. {@code "Row 7 (10063): unknown employee"}. */
    private List<String> errors;
}
