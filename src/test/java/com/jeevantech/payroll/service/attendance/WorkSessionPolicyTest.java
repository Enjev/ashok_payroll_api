package com.jeevantech.payroll.service.attendance;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The cutover that keeps work sessions from rewriting history: a day measured by its sessions is
 * worth less when it holds a gap, so days before the date keep being measured as they were paid.
 */
@DisplayName("Work sessions — the cutover date")
class WorkSessionPolicyTest {

    private static final LocalDate CUTOVER = LocalDate.of(2026, 9, 28);

    @Test
    @DisplayName("dates on or after the cutover are measured by their sessions")
    void appliesFromTheCutoverOnward() {
        WorkSessionPolicy policy = new WorkSessionPolicy(true, "2026-09-28");

        assertTrue(policy.isEnabled());
        assertEquals(CUTOVER, policy.getEffectiveFrom());
        assertTrue(policy.appliesTo(CUTOVER));
        assertTrue(policy.appliesTo(CUTOVER.plusMonths(1)));
    }

    @Test
    @DisplayName("earlier dates keep first-in to last-out, so a past month re-runs to what it was paid")
    void earlierDatesAreUntouched() {
        WorkSessionPolicy policy = new WorkSessionPolicy(true, "2026-09-28");

        assertFalse(policy.appliesTo(CUTOVER.minusDays(1)));
        assertFalse(policy.appliesTo(LocalDate.of(2026, 9, 1)));
    }

    @Test
    @DisplayName("switched off means nothing is measured by sessions")
    void disabledAppliesToNothing() {
        WorkSessionPolicy policy = new WorkSessionPolicy(false, "2026-09-28");

        assertFalse(policy.isEnabled());
        assertFalse(policy.appliesTo(CUTOVER.plusDays(10)));
    }

    @Test
    @DisplayName("a missing or unparseable date disables it rather than applying it to all of history")
    void aBadDateFailsSafe() {
        for (String raw : new String[]{null, "", "  ", "28-09-2026"}) {
            WorkSessionPolicy policy = new WorkSessionPolicy(true, raw);
            assertFalse(policy.isEnabled());
            assertNull(policy.getEffectiveFrom());
            assertFalse(policy.appliesTo(LocalDate.of(2030, 1, 1)));
        }
    }

    @Test
    @DisplayName("a null date is never in scope")
    void aNullDateIsNotInScope() {
        assertFalse(new WorkSessionPolicy(true, "2026-09-28").appliesTo(null));
    }
}
