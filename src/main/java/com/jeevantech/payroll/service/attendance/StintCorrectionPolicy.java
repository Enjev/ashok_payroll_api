package com.jeevantech.payroll.service.attendance;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * From which attendance date HR corrects a day stint by stint. Earlier months were already paid on
 * one in and one out. A blank date turns it off; an invalid one stops the application starting.
 */
@Component
public class StintCorrectionPolicy {

    private final LocalDate effectiveFrom;

    public StintCorrectionPolicy(
            @Value("${app.attendance.stint-correction.effective-from:}") String effectiveFrom) {
        this.effectiveFrom = effectiveFrom == null || effectiveFrom.isBlank()
                ? null : LocalDate.parse(effectiveFrom.trim());
    }

    public boolean appliesTo(LocalDate attendDate) {
        return effectiveFrom != null && attendDate != null && !attendDate.isBefore(effectiveFrom);
    }
}
