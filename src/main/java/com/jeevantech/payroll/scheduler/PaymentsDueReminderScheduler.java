package com.jeevantech.payroll.scheduler;

import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.service.salary.PaymentsDueService;
import com.jeevantech.payroll.service.system.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.*;

/**
 * Daily in-app reminder to HR, admin and the MD while any payment is overdue.
 *
 * <p>Sent once a day for as long as something stays overdue, so an unpaid bonus cannot be forgotten.
 * The people reminded are the active users holding any role in {@code app.payments-due.notify-roles}
 * (a code that no user has is simply skipped).</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentsDueReminderScheduler {

    private final PaymentsDueService paymentsDue;
    private final AuthUserRepository authUserRepository;
    private final NotificationService notificationService;

    @Value("${app.payments-due.notify-roles:ADMIN,SUPER_ADMIN,HR_ADMIN,HR_MANAGER,PAYROLL_ADMIN,MD}")
    private String notifyRoles;

    @Value("${app.payments-due.reminders-enabled:true}")
    private boolean enabled;

    @Scheduled(cron = "${app.payments-due.reminder-cron:0 0 9 * * *}")
    public void remindOverdue() {
        if (!enabled) return;
        try {
            sendReminders(LocalDate.now());
        } catch (RuntimeException ex) {
            log.error("Payments-due reminder failed: {}", ex.toString(), ex);
        }
    }

    /** Public for tests and a manual trigger; returns how many users were notified. */
    public int sendReminders(LocalDate today) {
        List<PaymentsDueService.TrackSummary> overdue = paymentsDue.summary(today).stream()
                .filter(s -> s.overdueCount() > 0).toList();
        if (overdue.isEmpty()) return 0;

        StringBuilder msg = new StringBuilder();
        for (PaymentsDueService.TrackSummary s : overdue) {
            if (msg.length() > 0) msg.append("; ");
            msg.append(label(s.track())).append(": ").append(s.overdueCount()).append(" overdue (Rs ")
               .append(s.overdueAmount().stripTrailingZeros().toPlainString()).append(", oldest ")
               .append(s.oldestDaysOverdue()).append(" days)");
        }

        Map<Integer, AuthUser> recipients = new LinkedHashMap<>();
        for (String code : notifyRoles.split(",")) {
            String c = code.trim();
            if (c.isEmpty()) continue;
            for (AuthUser u : authUserRepository.findActiveUsersByRoleCode(c)) recipients.put(u.getUserId(), u);
        }
        recipients.keySet().forEach(id -> notificationService.notifyUser(
                id, "Payments overdue", msg.toString(), "/salary/payments-due"));
        log.info("Payments-due reminder sent to {} user(s): {}", recipients.size(), msg);
        return recipients.size();
    }

    private static String label(String track) {
        return switch (track) {
            case "SALARY" -> "Salary";
            case "BONUS" -> "Bonus";
            case "EL" -> "EL";
            case "SETTLEMENT" -> "Settlement";
            default -> track;
        };
    }
}
