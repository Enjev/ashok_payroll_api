package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.exception.ValidationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Attendance lock - finalized or in payroll means no edits")
class AttendanceLockServiceTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);

    private AttendanceLockService service(boolean enabled) { return new AttendanceLockService(jdbc, enabled); }

    private void summaryStatus(String status) {
        when(jdbc.queryForList(anyString(), eq(String.class), any(Object[].class)))
                .thenReturn(status == null ? List.of() : List.of(status));
    }

    private void inPayroll(boolean in) {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), any(Object[].class))).thenReturn(in);
    }

    @Test
    @DisplayName("an open DRAFT month with no payroll can be edited")
    void draftIsOpen() {
        summaryStatus("DRAFT"); inPayroll(false);
        assertThat(service(true).status("E1", 2026, 12).locked()).isFalse();
    }

    @Test
    @DisplayName("no summary row yet is open")
    void noSummaryIsOpen() {
        summaryStatus(null); inPayroll(false);
        assertThat(service(true).status("E1", 2026, 12).locked()).isFalse();
    }

    @Test
    @DisplayName("a FINALIZED summary locks the month and the message says how to get out")
    void finalizedLocks() {
        summaryStatus("FINALIZED"); inPayroll(false);
        var s = service(true).status("E1", 2026, 12);
        assertThat(s.locked()).isTrue();
        assertThat(s.reason()).isEqualTo(AttendanceLockService.Reason.FINALIZED);
        assertThat(s.message()).contains("E1").contains("2026-12").contains("Revert");
    }

    @Test
    @DisplayName("being in a payroll run locks the month, and payroll wins over finalized")
    void payrollLocksAndWinsOverFinalized() {
        summaryStatus("FINALIZED"); inPayroll(true);
        var s = service(true).status("E1", 2026, 12);
        assertThat(s.reason()).isEqualTo(AttendanceLockService.Reason.PAYROLL);
        assertThat(s.message()).contains("payroll run").contains("Revert the payroll run");
    }

    @Test
    @DisplayName("assertEditable throws a ValidationException when locked")
    void assertThrows() {
        summaryStatus("FINALIZED"); inPayroll(false);
        assertThatThrownBy(() -> service(true).assertEditable("E1", LocalDate.of(2026, 12, 5)))
                .isInstanceOf(ValidationException.class).hasMessageContaining("finalized");
    }

    @Test
    @DisplayName("a leave spanning into a locked month is refused")
    void rangeChecksEveryMonth() {
        when(jdbc.queryForList(anyString(), eq(String.class), any(Object[].class)))
                .thenReturn(List.of("DRAFT")).thenReturn(List.of("FINALIZED"));
        inPayroll(false);
        assertThatThrownBy(() -> service(true).assertEditable("E1", LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 2)))
                .isInstanceOf(ValidationException.class).hasMessageContaining("2027-01");
    }

    @Test
    @DisplayName("switched off, nothing is checked at all")
    void disabled() {
        service(false).assertEditable("E1", LocalDate.of(2026, 12, 5));
        verifyNoInteractions(jdbc);
    }

    @Test
    @DisplayName("the entity listener refuses a write into a locked month and flags an allowed one stale")
    void listenerGuardsEntities() {
        AttendanceWriteListener listener = new AttendanceWriteListener();
        EmpMaster e = new EmpMaster();
        e.setEmpNo("E1");
        EmpAttendDailySummary d = new EmpAttendDailySummary();
        d.setEmployee(e);
        d.setAttendDate(LocalDate.of(2026, 12, 5));

        AttendanceChangeTracker tracker = mock(AttendanceChangeTracker.class);
        summaryStatus("FINALIZED"); inPayroll(false);
        new AttendanceWriteListener.Wiring(service(true), tracker);

        assertThatThrownBy(() -> listener.beforeWrite(d)).isInstanceOf(ValidationException.class);

        summaryStatus("DRAFT");
        listener.beforeWrite(d);          // open: no throw
        listener.afterWrite(d);           // flags the month stale
        verify(tracker).markChanged("E1", LocalDate.of(2026, 12, 5));
    }
}
