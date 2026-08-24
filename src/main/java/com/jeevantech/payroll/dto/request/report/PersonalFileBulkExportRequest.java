package com.jeevantech.payroll.dto.request.report;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PersonalFileBulkExportRequest {

    /**
     * Employees to export. The client resolves its own selection — whether that's ticked
     * rows or "everyone matching the current filter" — and sends explicit numbers, so the
     * server never has to reproduce the UI's filter semantics.
     *
     * <p>Capped because the whole run is held in memory as one zip and every report goes
     * through a single shared renderer; a cap makes the limit an explicit 400 rather than a
     * job that dies part-way through.
     */
    @NotEmpty(message = "Select at least one employee")
    @Size(max = 2000, message = "Bulk export is limited to 2000 employees per run")
    private List<@Pattern(regexp = "^[A-Za-z0-9_-]{1,20}$", message = "Invalid employee number") String> empNos;

    @Pattern(regexp = "^(ta|hi)$", message = "Report language must be 'ta' or 'hi'")
    private String lang;

    /**
     * False (the default) reuses any cached report, which makes a re-run over a mostly
     * unchanged roster nearly instant. True re-renders every employee.
     */
    private boolean forceRegenerate;
}
