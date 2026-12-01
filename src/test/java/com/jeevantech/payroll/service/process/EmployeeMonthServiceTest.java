package com.jeevantech.payroll.service.process;

import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EmployeeMonthServiceTest {

    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final EmployeeMonthService service = new EmployeeMonthService(jdbc);

    @Test
    void refusesAMonthThatIsNotYearDashMonth() {
        assertThrows(ValidationException.class, () -> service.view("10115", "October"));
    }

    @Test
    void unknownEmployeeIsNotFound() {
        when(jdbc.queryForList(anyString(), any(SqlParameterSource.class))).thenReturn(List.of());
        assertThrows(ResourceNotFoundException.class, () -> service.view("NOPE", "2026-10"));
    }

    @Test
    void sectionsWithNothingInThemComeBackEmptyNotMissing() {
        when(jdbc.queryForList(anyString(), any(SqlParameterSource.class))).thenAnswer(inv -> {
            String sql = inv.getArgument(0);
            return sql.contains("FROM emp_master")
                    ? List.of(Map.<String, Object>of("empNo", "10115", "empName", "Test", "status", "ACTIVE"))
                    : List.of();
        });

        Map<String, Object> view = service.view("10115", "2026-10");

        assertEquals("2026-10", view.get("payMonth"));
        assertNull(view.get("attendance"));
        assertNull(view.get("payrollRun"));
        assertEquals(List.of(), view.get("allowancesDeductions"));
        assertEquals(List.of(), view.get("payments"));
        assertTrue(view.containsKey("bonus"));
    }
}
