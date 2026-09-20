package com.jeevantech.payroll.service.attendance;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/**
 * <h1>The cutover date</h1>
 *
 * <p>This is the guard that stops the shift change from rewriting history. A shift decides a day's
 * expected minutes, and those decide the half-day line and the overtime minutes — so changing
 * which shift measures a day changes what the day is worth. Old days get recomputed routinely
 * (a correction approved, a punch imported late, Re-aggregate pressed on a past month), and
 * without a date every one of those would silently repay the day on new rules.
 *
 * <p>The monthly FINALIZED guard protects the monthly total. It does not protect the daily rows
 * underneath it. This does.
 */
@DisplayName("Shift inference — the cutover date")
class ShiftInferencePolicyTest {

    private static final LocalDate CUTOVER = LocalDate.of(2026, 9, 1);

    @Test
    @DisplayName("dates on or after the cutover are measured by the matched shift")
    void appliesFromTheCutoverOnward() {
        ShiftInferencePolicy policy = new ShiftInferencePolicy(true, "2026-09-01");

        assertTrue(policy.isEnabled());
        assertEquals(CUTOVER, policy.getEffectiveFrom());

        assertTrue(policy.appliesTo(CUTOVER), "the cutover day itself is included");
        assertTrue(policy.appliesTo(CUTOVER.plusDays(20)));
        assertTrue(policy.appliesTo(CUTOVER.plusYears(1)));
    }

    @Test
    @DisplayName("earlier dates keep the roster, so a closed month re-runs to what it was paid")
    void earlierDatesAreUntouched() {
        ShiftInferencePolicy policy = new ShiftInferencePolicy(true, "2026-09-01");

        assertFalse(policy.appliesTo(CUTOVER.minusDays(1)), "31 Aug stays roster-measured");
        assertFalse(policy.appliesTo(LocalDate.of(2026, 8, 1)));
        assertFalse(policy.appliesTo(LocalDate.of(2025, 1, 1)));
    }

    @Test
    @DisplayName("switched off means the roster measures everything")
    void disabledAppliesToNothing() {
        ShiftInferencePolicy policy = new ShiftInferencePolicy(false, "2026-09-01");

        assertFalse(policy.isEnabled());
        assertFalse(policy.appliesTo(CUTOVER));
        assertFalse(policy.appliesTo(CUTOVER.plusDays(30)));
    }

    @Test
    @DisplayName("a missing date disables inference rather than applying it to all of history")
    void aMissingDateFailsSafe() {
        // The fail-safe direction for a payroll input is the behaviour that was already signed
        // off. A forgotten property must not switch a new pay rule on across every past month.
        for (String raw : new String[]{null, "", "   "}) {
            ShiftInferencePolicy policy = new ShiftInferencePolicy(true, raw);
            assertFalse(policy.isEnabled(), "blank date should disable, not enable everywhere");
            assertNull(policy.getEffectiveFrom());
            assertFalse(policy.appliesTo(LocalDate.of(2020, 1, 1)));
            assertFalse(policy.appliesTo(LocalDate.of(2030, 1, 1)));
        }
    }

    @Test
    @DisplayName("an unparseable date disables inference instead of throwing on startup")
    void anUnparseableDateFailsSafe() {
        ShiftInferencePolicy policy = new ShiftInferencePolicy(true, "01-09-2026");

        assertFalse(policy.isEnabled());
        assertNull(policy.getEffectiveFrom());
        assertFalse(policy.appliesTo(CUTOVER));
    }

    @Test
    @DisplayName("a null date is never in scope")
    void aNullDateIsNotInScope() {
        ShiftInferencePolicy policy = new ShiftInferencePolicy(true, "2026-09-01");
        assertFalse(policy.appliesTo(null));
    }
}
