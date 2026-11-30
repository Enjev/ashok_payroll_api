package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.scheduler.PaymentsDueReminderScheduler;
import com.jeevantech.payroll.service.system.NotificationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@DisplayName("Payments due - overdue after the 10th of the following month")
class PaymentsDueServiceTest {

    @Test
    @DisplayName("due date is the 10th of the month after the item's month")
    void dueDate() {
        assertThat(PaymentsDueService.dueDate("2026-11", 10)).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(PaymentsDueService.dueDate("2026-12", 10)).isEqualTo(LocalDate.of(2027, 1, 10));
        assertThat(PaymentsDueService.dueDate(null, 10)).isNull();
        assertThat(PaymentsDueService.dueDate("N/A", 10)).isNull();
    }

    @Test
    @DisplayName("not overdue on the due date itself, overdue the day after, never without a due date")
    void daysOverdue() {
        LocalDate due = LocalDate.of(2026, 12, 10);
        assertThat(PaymentsDueService.daysOverdue(due, LocalDate.of(2026, 12, 10))).isZero();
        assertThat(PaymentsDueService.daysOverdue(due, LocalDate.of(2026, 12, 11))).isEqualTo(1);
        assertThat(PaymentsDueService.daysOverdue(due, LocalDate.of(2026, 12, 25))).isEqualTo(15);
        assertThat(PaymentsDueService.daysOverdue(null, LocalDate.of(2026, 12, 25))).isZero();
    }

    private PaymentsDueReminderScheduler scheduler(PaymentsDueService due, AuthUserRepository users, NotificationService n) {
        PaymentsDueReminderScheduler s = new PaymentsDueReminderScheduler(due, users, n);
        ReflectionTestUtils.setField(s, "notifyRoles", "HR_ADMIN, ADMIN, MD");
        ReflectionTestUtils.setField(s, "enabled", true);
        return s;
    }

    @Test
    @DisplayName("nothing overdue means nobody is bothered")
    void silentWhenNothingOverdue() {
        PaymentsDueService due = mock(PaymentsDueService.class);
        when(due.summary(any())).thenReturn(List.of(
                new PaymentsDueService.TrackSummary("BONUS", 5, BigDecimal.TEN, 0, BigDecimal.ZERO, 0)));
        NotificationService n = mock(NotificationService.class);

        assertThat(scheduler(due, mock(AuthUserRepository.class), n).sendReminders(LocalDate.now())).isZero();
        verifyNoInteractions(n);
    }

    @Test
    @DisplayName("overdue items notify each distinct user once, even if they hold two of the roles")
    void notifiesDistinctUsers() {
        PaymentsDueService due = mock(PaymentsDueService.class);
        when(due.summary(any())).thenReturn(List.of(
                new PaymentsDueService.TrackSummary("BONUS", 40, new BigDecimal("100000"), 40, new BigDecimal("100000"), 9),
                new PaymentsDueService.TrackSummary("EL", 2, new BigDecimal("5000"), 0, BigDecimal.ZERO, 0)));
        AuthUser hr = new AuthUser(); hr.setUserId(1);
        AuthUser both = new AuthUser(); both.setUserId(2);
        AuthUserRepository users = mock(AuthUserRepository.class);
        when(users.findActiveUsersByRoleCode("HR_ADMIN")).thenReturn(List.of(hr, both));
        when(users.findActiveUsersByRoleCode("ADMIN")).thenReturn(List.of(both));
        when(users.findActiveUsersByRoleCode("MD")).thenReturn(List.of());
        NotificationService n = mock(NotificationService.class);

        int sent = scheduler(due, users, n).sendReminders(LocalDate.now());

        assertThat(sent).isEqualTo(2);
        verify(n).notifyUser(eq(1), eq("Payments overdue"), contains("Bonus: 40 overdue"), eq("/salary/payments-due"));
        verify(n).notifyUser(eq(2), anyString(), anyString(), anyString());
        verify(n, never()).notifyUser(eq(3), anyString(), anyString(), anyString());
    }
}
