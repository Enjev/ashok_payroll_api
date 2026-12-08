package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.audit.ActorContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Keeps the monthly attendance summary honest about the daily records underneath it.
 *
 * <p>When anything under an employee's month changes (a daily record, a punch, an approved leave),
 * {@link #markChanged} flags the DRAFT summary <b>stale in the same transaction</b> and, once that
 * transaction has committed, re-aggregates it in the background.</p>
 *
 * <h3>Why "after commit"</h3>
 * The earlier fire-and-forget {@code CompletableFuture.runAsync} was started inside the editing
 * transaction. The background thread could read the daily rows before the edit committed, so the
 * summary was rebuilt from the old data and looked up to date while it was not. Re-aggregating only
 * after commit removes that race.
 *
 * <h3>If the re-aggregation does not happen</h3>
 * The stale flag stays set: the UI shows the summary as stale and finalize refuses it. A sweep
 * every few minutes retries whatever is still stale, so a failed or lost background run heals itself.
 *
 * <p>FINALIZED summaries are never touched here; the lock ({@link AttendanceLockService}) stops the
 * edit before it gets this far.</p>
 */
@Slf4j
@Service
public class AttendanceChangeTracker {

    /** Transaction-scoped set of "empNo|year|month" already queued, so a bulk edit queues each once. */
    private static final String QUEUED_KEY = AttendanceChangeTracker.class.getName() + ".queued";

    private final JdbcTemplate jdbc;
    private final MonthlyAttendanceConsolidationService consolidationService;
    private final Executor executor;
    private final long debounceMs;

    /** Employee-months already waiting out the debounce; a burst of writes queues one re-aggregation. */
    private final Set<String> pending = ConcurrentHashMap.newKeySet();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "attendance-resync-timer");
        t.setDaemon(true);
        return t;
    });

    public AttendanceChangeTracker(JdbcTemplate jdbc,
                                   MonthlyAttendanceConsolidationService consolidationService,
                                   @Qualifier("batchTaskExecutor") Executor executor,
                                   @org.springframework.beans.factory.annotation.Value("${app.attendance-sync.debounce-ms:5000}") long debounceMs) {
        this.jdbc = jdbc;
        this.consolidationService = consolidationService;
        this.executor = executor;
        this.debounceMs = debounceMs;
    }

    public void markChanged(String empNo, LocalDate date) {
        if (empNo == null || date == null) return;
        markChanged(empNo, date.getYear(), date.getMonthValue());
    }

    public void markChanged(String empNo, int year, int month) {
        if (empNo == null) return;

        // Same connection / transaction as the edit: the flag commits or rolls back with it.
        jdbc.update("UPDATE emp_attend_monthly_summary "
                  + "SET is_stale = TRUE, stale_since = COALESCE(stale_since, ?) "
                  + "WHERE emp_no = ? AND summary_year = ? AND summary_month = ? AND status = 'DRAFT'",
                LocalDateTime.now(), empNo, year, month);

        String key = empNo + "|" + year + "|" + month;
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            reconsolidateAsync(empNo, year, month);
            return;
        }
        @SuppressWarnings("unchecked")
        Set<String> queued = (Set<String>) TransactionSynchronizationManager.getResource(QUEUED_KEY);
        if (queued == null) {
            queued = new HashSet<>();
            TransactionSynchronizationManager.bindResource(QUEUED_KEY, queued);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    @SuppressWarnings("unchecked")
                    Set<String> keys = (Set<String>) TransactionSynchronizationManager.unbindResourceIfPossible(QUEUED_KEY);
                    if (status != STATUS_COMMITTED || keys == null) return;   // rolled back: nothing changed
                    for (String k : keys) {
                        String[] p = k.split("\\|");
                        reconsolidateAsync(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]));
                    }
                }
            });
        }
        queued.add(key);
    }

    /**
     * Queues a re-aggregation after a short pause. The device feed and the daily seeding write many
     * rows for the same employee in a burst; without the pause each write would trigger its own run.
     * The summary is already flagged stale, so nobody reads old numbers during the pause.
     */
    private void reconsolidateAsync(String empNo, int year, int month) {
        String key = empNo + "|" + year + "|" + month;
        if (!pending.add(key)) return;             // one is already waiting; it will read everything committed so far
        // Captured here, on the editing thread: the timer thread has no user.
        Runnable resync = ActorContext.wrap(() -> reconsolidate(empNo, year, month));
        timer.schedule(() -> {
            pending.remove(key);                    // removed first: a write landing during the run queues another
            try {
                executor.execute(resync);
            } catch (RuntimeException rejected) {
                log.warn("Re-consolidation of emp={} {}-{} was not queued ({}); the stale sweep will pick it up",
                        empNo, year, month, rejected.getMessage());
            }
        }, debounceMs, TimeUnit.MILLISECONDS);
    }

    /** Re-aggregates one employee-month. A failure leaves the stale flag set for the sweep. */
    void reconsolidate(String empNo, int year, int month) {
        try {
            consolidationService.consolidateForEmployee(empNo, year, month);
        } catch (RuntimeException ex) {
            // A FINALIZED month is a ValidationException here and is expected; anything else is
            // worth a warning because the summary stays stale until the sweep gets it.
            log.warn("Re-consolidation of emp={} {}-{} did not complete ({}); it stays stale until retried",
                    empNo, year, month, ex.getMessage());
        }
    }

    /**
     * Safety net: re-aggregates DRAFT summaries still flagged stale (a background run that failed,
     * was lost to a restart, or was rejected by a full queue). Bounded per sweep.
     */
    @Scheduled(fixedDelayString = "${app.attendance-sync.sweep-ms:300000}",
               initialDelayString = "${app.attendance-sync.sweep-initial-ms:120000}")
    public void sweepStale() {
        List<Map<String, Object>> rows;
        try {
            rows = jdbc.queryForList(
                    "SELECT emp_no, summary_year, summary_month FROM emp_attend_monthly_summary "
                  + "WHERE is_stale = TRUE AND status = 'DRAFT' "
                  + "AND stale_since < NOW() - INTERVAL '2 minutes' "
                  + "ORDER BY stale_since LIMIT 200");
        } catch (RuntimeException ex) {
            log.debug("Stale sweep skipped: {}", ex.getMessage());
            return;
        }
        for (Map<String, Object> r : rows) {
            reconsolidate((String) r.get("emp_no"),
                    ((Number) r.get("summary_year")).intValue(),
                    ((Number) r.get("summary_month")).intValue());
        }
        if (!rows.isEmpty()) log.info("Stale attendance sweep re-consolidated {} employee-month(s)", rows.size());
    }
}
