package com.jeevantech.payroll.service.process;

import com.jeevantech.payroll.exception.ValidationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Records of an employee in a payroll run are locked, whatever the month")
class PayrollRunLockTest {

    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final PayrollPrerequisiteGuard guard =
            new PayrollPrerequisiteGuard(jdbc, new PayrollProcessPolicy(true, "2026-12", false));

    @Test
    @DisplayName("a month before the guided process is locked too")
    void earlierMonthIsLocked() {
        when(jdbc.queryForList(anyString(), any(SqlParameterSource.class), eq(String.class)))
                .thenReturn(List.of("12992"));

        assertThrows(ValidationException.class,
                () -> guard.assertNotInPayrollRun("2026-11", List.of("12992"), "allowances and deductions"));
    }

    @Test
    @DisplayName("ending an open period after the run month is allowed")
    void endingAfterRunMonthIsAllowed() {
        novemberIsRun();

        assertDoesNotThrow(() -> guard.assertPeriodChangeNotInRun("12992", LocalDate.of(2026, 10, 1), null,
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 15), "travel deductions"));
    }

    @Test
    @DisplayName("ending a period inside or before the run month is refused")
    void endingInsideRunMonthIsRefused() {
        novemberIsRun();

        assertThrows(ValidationException.class, () -> guard.assertPeriodChangeNotInRun("12992",
                LocalDate.of(2026, 10, 1), null, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 15),
                "travel deductions"));
    }

    @Test
    @DisplayName("moving a start date across the run month is refused")
    void movingStartAcrossRunMonthIsRefused() {
        novemberIsRun();

        assertThrows(ValidationException.class, () -> guard.assertPeriodChangeNotInRun("12992",
                LocalDate.of(2026, 10, 1), null, LocalDate.of(2026, 12, 1), null, "the shift roster"));
    }

    @Test
    @DisplayName("a salary revision dated in a month already run is refused, naming the earliest date")
    void revisionInsideRunMonthIsRefused() {
        when(jdbc.queryForList(anyString(), any(SqlParameterSource.class), eq(String.class)))
                .thenReturn(List.of("2026-11"));

        ValidationException e = assertThrows(ValidationException.class,
                () -> guard.assertSalaryEffectiveAfterRuns("12992", LocalDate.of(2026, 11, 1)));

        assertTrue(e.getMessage().contains("1 December 2026"), e.getMessage());
    }

    @Test
    @DisplayName("a salary revision dated after every run is allowed")
    void revisionAfterRunsIsAllowed() {
        when(jdbc.queryForList(anyString(), any(SqlParameterSource.class), eq(String.class)))
                .thenReturn(List.of());

        assertDoesNotThrow(() -> guard.assertSalaryEffectiveAfterRuns("12992", LocalDate.of(2026, 12, 1)));
    }

    /** Answers the run-month query the way the database would when only November 2026 has been run. */
    private void novemberIsRun() {
        when(jdbc.queryForList(anyString(), any(SqlParameterSource.class), eq(String.class))).thenAnswer(call -> {
            SqlParameterSource p = call.getArgument(1);
            boolean covered = "2026-11".compareTo((String) p.getValue("f")) >= 0
                    && "2026-11".compareTo((String) p.getValue("t")) <= 0;
            return covered ? List.of("2026-11") : List.of();
        });
    }

    @Test
    @DisplayName("an employee who is in no run can still be changed")
    void notInRunIsOpen() {
        when(jdbc.queryForList(anyString(), any(SqlParameterSource.class), eq(String.class)))
                .thenReturn(List.of());

        assertDoesNotThrow(
                () -> guard.assertNotInPayrollRun("2026-11", List.of("12992"), "allowances and deductions"));
    }
}
