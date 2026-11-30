package com.jeevantech.payroll.service.process;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Payroll process policy - earlier months are left alone")
class PayrollProcessPolicyTest {

    @Test
    @DisplayName("months before the cutover are not governed, from the cutover on they are")
    void cutover() {
        PayrollProcessPolicy p = new PayrollProcessPolicy(true, "2026-12", false);
        assertThat(p.isEnforced("2026-11")).isFalse();
        assertThat(p.isEnforced("2025-01")).isFalse();
        assertThat(p.isEnforced("2026-12")).isTrue();
        assertThat(p.isEnforced("2027-03")).isTrue();
        assertThat(p.isEnforced(2026, 12)).isTrue();
    }

    @Test
    @DisplayName("switched off, nothing is enforced; junk input never enforces")
    void offAndJunk() {
        assertThat(new PayrollProcessPolicy(false, "2026-12", false).isEnforced("2027-01")).isFalse();
        PayrollProcessPolicy p = new PayrollProcessPolicy(true, "2026-12", false);
        assertThat(p.isEnforced((String) null)).isFalse();
        assertThat(p.isEnforced("garbage")).isFalse();
    }

    @Test
    @DisplayName("a bad cutover setting falls back to a safe default instead of failing startup")
    void badConfig() {
        assertThat(new PayrollProcessPolicy(true, "not-a-month", false).enforceFrom()).isEqualTo("2026-12");
    }
}
