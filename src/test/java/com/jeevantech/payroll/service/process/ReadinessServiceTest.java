package com.jeevantech.payroll.service.process;

import com.jeevantech.payroll.service.process.readiness.ReadinessCheck;
import com.jeevantech.payroll.service.process.readiness.ReadinessIssue;
import com.jeevantech.payroll.service.process.readiness.ReadinessService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@DisplayName("Readiness report - problems are reported once, up front")
class ReadinessServiceTest {

    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);

    @Test
    @DisplayName("blockers and warnings are counted per employee and per area")
    void counts() {
        ReadinessCheck a = ReadinessCheck.of("Attendance", ctx -> List.of(
                ReadinessIssue.blocker("E1", "Attendance", "PENDING_LEAVE", "1 leave pending", "/leave"),
                ReadinessIssue.warning("E2", "Attendance", "X", "fyi", null)));
        ReadinessCheck b = ReadinessCheck.of("Bank & payment", ctx -> List.of(
                ReadinessIssue.blocker("E1", "Bank & payment", "NO_PRIMARY_BANK", "no bank", null)));
        var report = new ReadinessService(List.of(a, b), jdbc).run("2026-12", List.of("E1", "E2", "E3"));

        assertThat(report.memberCount()).isEqualTo(3);
        assertThat(report.blockerCount()).isEqualTo(2);
        assertThat(report.warningCount()).isEqualTo(1);
        assertThat(report.blockedEmployees()).isEqualTo(1);           // E2 only has a warning, E3 nothing
        assertThat(report.blockersByArea()).containsEntry("Attendance", 1).containsEntry("Bank & payment", 1);
        assertThat(report.clear()).isFalse();
    }

    @Test
    @DisplayName("a check that crashes can never read as all clear: it blocks everyone")
    void crashingCheckBlocks() {
        ReadinessCheck broken = ReadinessCheck.of("Salary setup", ctx -> { throw new IllegalStateException("boom"); });
        var report = new ReadinessService(List.of(broken), jdbc).run("2026-12", List.of("E1", "E2"));

        assertThat(report.clear()).isFalse();
        assertThat(report.blockedEmployees()).isEqualTo(2);
        assertThat(report.employees().get(0).issues().get(0).code()).isEqualTo("CHECK_FAILED");
    }

    @Test
    @DisplayName("an empty batch is clear (and is stopped elsewhere, by having no members)")
    void emptyBatch() {
        var report = new ReadinessService(List.of(), jdbc).run("2026-12", List.of());
        assertThat(report.clear()).isTrue();
        assertThat(report.memberCount()).isZero();
    }
}
