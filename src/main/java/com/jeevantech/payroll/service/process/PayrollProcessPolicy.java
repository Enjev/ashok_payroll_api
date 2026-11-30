package com.jeevantech.payroll.service.process;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;

/**
 * Which months the guided payroll process governs.
 *
 * <p>Months before {@code app.payroll-process.enforce-from} were paid before the process existed:
 * they have no batch, their runs, payslips and distributions stay exactly as they were and keep
 * showing in Payroll History, and none of the new step gates apply to them. From that month on, the
 * downstream modules (allowances/deductions, overtime pay, EL grants, run creation) require the
 * month's attendance to be finalized and the employee to be in a batch.</p>
 *
 * <p>Set it to the first month you want to run through the process. {@code app.payroll-process.enabled=false}
 * turns the gating off entirely (the process page still works, it just stops being mandatory).</p>
 */
@Component
public class PayrollProcessPolicy {

    private final boolean enabled;
    private final YearMonth enforceFrom;
    private final boolean legacyPagesVisible;

    public PayrollProcessPolicy(
            @Value("${app.payroll-process.enabled:true}") boolean enabled,
            @Value("${app.payroll-process.enforce-from:2026-12}") String enforceFrom,
            @Value("${app.payroll-process.legacy-pages-visible:false}") boolean legacyPagesVisible) {
        this.enabled = enabled;
        YearMonth parsed;
        try {
            parsed = YearMonth.parse(enforceFrom);
        } catch (DateTimeParseException ex) {
            parsed = YearMonth.of(2026, 12);
        }
        this.enforceFrom = parsed;
        this.legacyPagesVisible = legacyPagesVisible;
    }

    /** True if the guided process is mandatory for this pay month ({@code YYYY-MM}). */
    public boolean isEnforced(String payMonth) {
        if (!enabled || payMonth == null) return false;
        try {
            return !YearMonth.parse(payMonth).isBefore(enforceFrom);
        } catch (DateTimeParseException ex) {
            return false;
        }
    }

    public boolean isEnforced(int year, int month) {
        return isEnforced(String.format("%04d-%02d", year, month));
    }

    public boolean isEnabled() { return enabled; }

    public String enforceFrom() { return enforceFrom.toString(); }

    /** Whether the old stand-alone pages are shown in the menu. They work either way. */
    public boolean legacyPagesVisible() { return legacyPagesVisible; }
}
