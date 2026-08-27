package com.jeevantech.payroll.dto.request.salary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Payload for the irreversible run transitions — recall, discard and unapprove.
 *
 * <p>The reason is <b>mandatory</b>: it is written to the audit trail and shown to whoever reviews
 * the month. An action that changes what people were paid, with no recorded justification, is not
 * auditable.</p>
 */
@Data
public class PayrollRunActionRequest {

    /** Why this action is being taken. Recorded permanently in {@code payroll_run_audit}. */
    @NotBlank(message = "A reason is required — it is recorded in the audit trail.")
    @Size(max = 2000)
    private String reason;

    /**
     * Bypass the recall window (default 24 hours after publish).
     *
     * <p>Intended for a privileged role and fully audited — the audit reason is annotated with
     * {@code [WINDOW OVERRIDE]}. Before this existed the window was absolute, so past it the only
     * remedy was manual SQL against live payroll data.</p>
     */
    private boolean overrideWindow = false;
}
