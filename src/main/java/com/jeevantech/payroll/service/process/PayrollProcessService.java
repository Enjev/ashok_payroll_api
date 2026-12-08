package com.jeevantech.payroll.service.process;

import com.jeevantech.payroll.dto.request.salary.PayrollRunRequest;
import com.jeevantech.payroll.dto.response.salary.PayrollRunResponse;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.service.attendance.AttendanceFreshnessService;
import com.jeevantech.payroll.service.attendance.MonthlyAttendanceConsolidationService;
import com.jeevantech.payroll.service.process.BatchStore.Batch;
import com.jeevantech.payroll.service.process.ProcessViews.*;
import com.jeevantech.payroll.service.process.readiness.ReadinessService;
import com.jeevantech.payroll.service.salary.PayrollRunService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.YearMonth;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

import static com.jeevantech.payroll.service.process.ProcessSteps.*;
import static com.jeevantech.payroll.service.process.ProcessViews.DONE;
import static com.jeevantech.payroll.service.process.ProcessViews.IN_PROGRESS;
import static com.jeevantech.payroll.service.process.ProcessViews.LOCKED;
import static com.jeevantech.payroll.service.process.ProcessViews.NOT_APPLICABLE;
import static com.jeevantech.payroll.service.process.ProcessViews.TODO;

/**
 * Runs a batch of employees through the monthly payroll steps, in order, with the order enforced here
 * on the server (the page is only a view of it: calling the API directly, or from an old page, cannot
 * skip a step).
 *
 * <p>It orchestrates the services that already exist (consolidation, payroll run, publish); it does
 * not reimplement them. Anything the batch does to a payroll run goes through {@link PayrollRunService}
 * and so keeps that service's own rules, including the two-person approval.</p>
 *
 * <p>Deliberately not {@code @Transactional} at class level: the payroll run must be committed before
 * its asynchronous computation starts, and bulk finalize must commit employee by employee so one
 * failure cannot undo the rest. Each {@link BatchStore} call is atomic on its own.</p>
 */
@Slf4j
@Service
public class PayrollProcessService {

    private static final Set<String> LIVE_RUN = Set.of("DRAFT", "COMPUTED", "APPROVED", "PUBLISHING", "PUBLISHED");
    private static final Set<String> APPROVED_OR_BEYOND = Set.of("APPROVED", "PUBLISHING", "PUBLISHED");

    private final BatchStore store;
    private final NamedParameterJdbcTemplate jdbc;
    private final ReadinessService readinessService;
    private final AttendanceFreshnessService freshness;
    private final MonthlyAttendanceConsolidationService consolidation;
    private final PayrollRunService runService;
    private final PayrollProcessPolicy policy;
    private final Executor executor;
    private final AttendanceClearAndRevertService clearAndRevert;

    public PayrollProcessService(BatchStore store, NamedParameterJdbcTemplate jdbc, ReadinessService readinessService,
                                 AttendanceFreshnessService freshness,
                                 MonthlyAttendanceConsolidationService consolidation, PayrollRunService runService,
                                 PayrollProcessPolicy policy, @Qualifier("batchTaskExecutor") Executor executor,
                                 AttendanceClearAndRevertService clearAndRevert) {
        this.clearAndRevert = clearAndRevert;
        this.store = store;
        this.jdbc = jdbc;
        this.readinessService = readinessService;
        this.freshness = freshness;
        this.consolidation = consolidation;
        this.runService = runService;
        this.policy = policy;
        this.executor = executor;
    }

    // ══════════════════════════════════════════════════════════════════════
    //  CREATE / MEMBERSHIP
    // ══════════════════════════════════════════════════════════════════════

    /**
     * Who is in a new batch. The dimension filters (branch, division, department) narrow each other
     * (Spinning AND Night shift department); explicit employees are added on top of whatever they
     * select. Leave a dimension empty to mean "any".
     */
    public record Scope(List<Integer> branchIds, List<Integer> divisionIds, List<Integer> departmentIds,
                        List<Integer> salaryCategoryIds, List<String> empNos) {
        boolean hasFilters() {
            return !isEmpty(branchIds) || !isEmpty(divisionIds) || !isEmpty(departmentIds) || !isEmpty(salaryCategoryIds);
        }
        private static boolean isEmpty(List<?> l) { return l == null || l.isEmpty(); }
    }

    public CreateResult createBatch(String payMonth, String name, Scope scope, String scopeDesc, String actor) {
        YearMonth ym = parseMonth(payMonth);
        if (name == null || name.isBlank()) throw new ValidationException("Give the batch a name.");
        if (scope == null || (!scope.hasFilters() && (scope.empNos() == null || scope.empNos().isEmpty()))) {
            throw new ValidationException("Select at least one branch, division, department, salary category or employee.");
        }

        List<String> notActive = new ArrayList<>();
        List<String> joinsLater = new ArrayList<>();
        Set<String> candidates = new LinkedHashSet<>();

        if (scope.hasFilters()) {
            StringBuilder sql = new StringBuilder(
                    "SELECT e.emp_no FROM emp_master e JOIN emp_job_detail j ON j.emp_no = e.emp_no "
                  + "WHERE e.status = 'ACTIVE' AND (j.date_of_joining IS NULL OR j.date_of_joining <= :monthEnd)");
            MapSqlParameterSource p = new MapSqlParameterSource("monthEnd", java.sql.Date.valueOf(ym.atEndOfMonth()));
            if (scope.branchIds() != null && !scope.branchIds().isEmpty()) { sql.append(" AND j.branch_id IN (:b)"); p.addValue("b", scope.branchIds()); }
            if (scope.divisionIds() != null && !scope.divisionIds().isEmpty()) { sql.append(" AND j.division_fk IN (:d)"); p.addValue("d", scope.divisionIds()); }
            if (scope.departmentIds() != null && !scope.departmentIds().isEmpty()) { sql.append(" AND j.department_fk IN (:p)"); p.addValue("p", scope.departmentIds()); }
            if (scope.salaryCategoryIds() != null && !scope.salaryCategoryIds().isEmpty()) { sql.append(" AND j.salary_category_fk IN (:c)"); p.addValue("c", scope.salaryCategoryIds()); }
            sql.append(" ORDER BY e.emp_no");
            candidates.addAll(jdbc.queryForList(sql.toString(), p, String.class));
        }

        if (scope.empNos() != null && !scope.empNos().isEmpty()) {
            List<String> wanted = scope.empNos().stream().filter(Objects::nonNull).map(String::trim)
                    .filter(s -> !s.isEmpty()).distinct().toList();
            Map<String, Object[]> info = new HashMap<>();
            jdbc.query("SELECT e.emp_no, e.status, j.date_of_joining FROM emp_master e "
                     + "LEFT JOIN emp_job_detail j ON j.emp_no = e.emp_no WHERE e.emp_no IN (:e)",
                    new MapSqlParameterSource("e", wanted),
                    rs -> { info.put(rs.getString(1), new Object[]{rs.getString(2), rs.getDate(3)}); });
            for (String e : wanted) {
                Object[] r = info.get(e);
                if (r == null || !"ACTIVE".equalsIgnoreCase((String) r[0])) { notActive.add(e); continue; }
                java.sql.Date doj = (java.sql.Date) r[1];
                if (doj != null && doj.toLocalDate().isAfter(ym.atEndOfMonth())) { joinsLater.add(e); continue; }
                candidates.add(e);
            }
        }
        if (candidates.isEmpty()) {
            throw new ValidationException("No active employees match that selection for " + payMonth + ".");
        }

        String scopeType = scope.hasFilters() && scope.empNos() != null && !scope.empNos().isEmpty() ? "MIXED"
                : scope.hasFilters() ? primaryDimension(scope) : "EMPLOYEES";
        long id = store.insertBatch(payMonth, name.trim(), scopeType, scopeDesc, actor);
        List<String> clashed = store.addMembers(id, payMonth, candidates, actor);
        int added = candidates.size() - clashed.size();
        if (added == 0) {
            store.setStatus(id, "CANCELLED", actor);
            throw new ValidationException("Every selected employee is already in another batch for " + payMonth
                    + ": " + String.join(", ", clashed.stream().limit(10).toList()));
        }
        store.event(id, null, "BATCH_CREATED", added + " employee(s); " + clashed.size() + " already in another batch", actor);
        return new CreateResult(id, added, clashed, notActive, joinsLater);
    }

    private static String primaryDimension(Scope s) {
        int n = (s.branchIds() != null && !s.branchIds().isEmpty() ? 1 : 0)
              + (s.divisionIds() != null && !s.divisionIds().isEmpty() ? 1 : 0)
              + (s.departmentIds() != null && !s.departmentIds().isEmpty() ? 1 : 0)
              + (s.salaryCategoryIds() != null && !s.salaryCategoryIds().isEmpty() ? 1 : 0);
        if (n > 1) return "MIXED";
        if (s.salaryCategoryIds() != null && !s.salaryCategoryIds().isEmpty()) return "SALARY_CATEGORY";
        if (s.departmentIds() != null && !s.departmentIds().isEmpty()) return "DEPARTMENT";
        if (s.divisionIds() != null && !s.divisionIds().isEmpty()) return "DIVISION";
        return "BRANCH";
    }

    public List<String> addEmployees(long batchId, List<String> empNos, String actor) {
        Batch b = requireBatch(batchId);
        assertMembershipOpen(b);
        // Someone who joins after this pay month ends belongs to a later month, never to this batch.
        List<String> late = jdbc.queryForList("SELECT emp_no FROM emp_job_detail WHERE emp_no IN (:e) AND date_of_joining > :end",
                new MapSqlParameterSource("e", empNos).addValue("end", java.sql.Date.valueOf(YearMonth.parse(b.payMonth()).atEndOfMonth())), String.class);
        if (!late.isEmpty()) {
            throw new ValidationException("These employees join after " + b.payMonth() + " and cannot be in this month's batch: "
                    + String.join(", ", late.stream().limit(10).toList()));
        }
        List<String> clashed = store.addMembers(batchId, b.payMonth(), empNos, actor);
        store.event(batchId, null, "MEMBERS_ADDED", (empNos.size() - clashed.size()) + " added", actor);
        return clashed;
    }

    /** Take an employee out of this batch (to a later one) — the answer to "fix it, or hold back". */
    public void holdBack(long batchId, String empNo, String reason, String actor) {
        Batch b = requireBatch(batchId);
        assertMembershipOpen(b);
        if (reason == null || reason.isBlank()) throw new ValidationException("Say why the employee is being held back.");
        store.hold(batchId, empNo, reason.trim(), actor);
        store.event(batchId, null, "HELD_BACK", empNo + ": " + reason.trim(), actor);
    }

    public void cancelBatch(long batchId, String actor) {
        Batch b = requireBatch(batchId);
        b = reconcile(b);
        if (!"OPEN".equals(b.status())) {
            throw new ValidationException("Only a batch with no payroll run can be cancelled. Close it, or discard the run first.");
        }
        store.releaseAll(batchId, actor);
        store.setStatus(batchId, "CANCELLED", actor);
        store.event(batchId, null, "BATCH_CANCELLED", null, actor);
    }

    private void assertMembershipOpen(Batch b) {
        b = reconcile(b);
        if (!"OPEN".equals(b.status())) {
            throw new ValidationException("This batch's membership is frozen: a payroll run exists for it. "
                    + "Discard or revert the run first to change who is in it, or put the employee in a new batch.");
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    //  READ
    // ══════════════════════════════════════════════════════════════════════

    public List<BatchView> list(String payMonth) {
        List<BatchView> out = new ArrayList<>();
        for (Batch b : store.listBatches(payMonth)) out.add(view(b.id()));
        return out;
    }

    public BatchView view(long batchId) {
        Batch b = reconcile(requireBatch(batchId));
        List<String> live = store.liveMemberEmpNos(b.id());
        List<BatchStore.Member> all = store.members(b.id());
        int held = (int) all.stream().filter(m -> "HELD".equals(m.state())).count();
        RunInfo run = runInfo(b.payrollRunId());
        List<StepView> steps = evaluate(b, live, run);
        int current = 0;
        for (StepView s : steps) {
            if (s.status().equals(DONE) || s.status().equals(NOT_APPLICABLE)) current = s.number(); else break;
        }
        return new BatchView(b.id(), b.payMonth(), b.name(), b.scopeType(), b.scopeDesc(), b.status(), live.size(), held,
                run != null && LIVE_RUN.contains(run.status()), run, Math.min(current + 1, steps.size()),
                policy.isEnforced(b.payMonth()), steps, b.createdBy(), b.createdAt());
    }

    public List<MemberView> members(long batchId) {
        Batch b = requireBatch(batchId);
        YearMonth ym = YearMonth.parse(b.payMonth());
        List<BatchStore.Member> ms = store.members(batchId);
        List<String> emps = ms.stream().map(BatchStore.Member::empNo).toList();
        Map<String, String> names = names(emps);
        Map<String, String[]> sum = summaryState(ym, emps);
        Set<String> stale = freshness.staleEmpNos(ym.getYear(), ym.getMonthValue());
        return ms.stream().map(m -> new MemberView(m.empNo(), names.getOrDefault(m.empNo(), m.empNo()), m.state(),
                m.holdReason(), m.heldBy(), m.heldAt(), sum.containsKey(m.empNo()) ? sum.get(m.empNo())[1] : null,
                stale.contains(m.empNo()))).toList();
    }

    public ReadinessService.Report readiness(long batchId) {
        Batch b = requireBatch(batchId);
        return readinessService.run(b.payMonth(), store.liveMemberEmpNos(batchId));
    }

    public List<BatchStore.Event> events(long batchId) {
        requireBatch(batchId);
        return store.events(batchId);
    }

    // ══════════════════════════════════════════════════════════════════════
    //  STEP EVALUATION — the single source of truth for "what is done / what is next"
    // ══════════════════════════════════════════════════════════════════════

    private List<StepView> evaluate(Batch b, List<String> live, RunInfo run) {
        YearMonth ym = YearMonth.parse(b.payMonth());
        Map<String, BatchStore.StepRecord> recs = store.stepRecords(b.id());
        Map<String, String[]> sum = summaryState(ym, live);
        Set<String> stale = freshness.staleEmpNos(ym.getYear(), ym.getMonthValue());
        boolean runLive = run != null && LIVE_RUN.contains(run.status());
        int n = live.size();

        List<StepView> out = new ArrayList<>();
        boolean prereqOk = true;
        String blockedBy = null;

        for (int i = 0; i < ProcessSteps.ALL.size(); i++) {
            Def d = ProcessSteps.ALL.get(i);
            int number = i + 1;
            String status;
            int done = 0, total = n;
            String message = null;
            BatchStore.StepRecord rec = recs.get(d.key());

            switch (d.key()) {
                case READINESS -> {
                    if (runLive) {
                        // Only a live run proves the batch was cleared; it is not re-judged afterwards.
                        // Finalized attendance proves nothing: it can be finalized on its own page, or the
                        // data can change later, so the check is always run for real until a run exists.
                        status = n > 0 ? DONE : TODO;
                        done = n;
                    } else if (n == 0) {
                        status = TODO; message = "The batch has no employees.";
                    } else {
                        ReadinessService.Report r = readinessService.run(b.payMonth(), live);
                        done = n - r.blockedEmployees();
                        status = r.clear() ? DONE : TODO;
                        message = r.clear() ? null : r.blockedEmployees() + " employee(s) have problems to fix or hold back ("
                                + r.blockerCount() + " issue(s)).";
                    }
                }
                case ATTENDANCE_SYNC -> {
                    for (String e : live) {
                        String[] s = sum.get(e);
                        if (s != null && ("FINALIZED".equals(s[1]) || !stale.contains(e))) done++;
                    }
                    status = done == n && n > 0 ? DONE : (done > 0 ? IN_PROGRESS : TODO);
                    if (done < n) message = (n - done) + " employee(s) have no summary or a stale one.";
                }
                case ATTENDANCE_FINALIZE -> {
                    for (String e : live) { String[] s = sum.get(e); if (s != null && "FINALIZED".equals(s[1])) done++; }
                    status = done == n && n > 0 ? DONE : (done > 0 ? IN_PROGRESS : TODO);
                    if (done < n) message = (n - done) + " employee(s) not finalized yet.";
                }
                case RUN_PAYROLL -> {
                    done = runLive && !"DRAFT".equals(run.status()) ? n : 0;
                    status = runLive ? ("DRAFT".equals(run.status()) ? IN_PROGRESS : DONE) : TODO;
                    if (runLive && "DRAFT".equals(run.status())) message = "Payroll is being computed...";
                    if (run != null && !runLive) message = "Previous run #" + run.id() + " is " + run.status() + "; create a new one.";
                }
                case APPROVE -> {
                    boolean ok = runLive && APPROVED_OR_BEYOND.contains(run.status());
                    done = ok ? n : 0;
                    status = ok ? DONE : TODO;
                    if (ok) message = "Approved by " + run.approvedBy();
                }
                case PUBLISH -> {
                    boolean ok = runLive && "PUBLISHED".equals(run.status());
                    done = ok ? n : 0;
                    status = ok ? DONE : (runLive && "PUBLISHING".equals(run.status()) ? IN_PROGRESS : TODO);
                }
                case DISTRIBUTE -> {
                    int[] c = distributionProgress(b, runLive && "PUBLISHED".equals(run.status()));
                    done = c[0]; total = c[1];
                    status = total > 0 && done >= total ? DONE : (done > 0 ? IN_PROGRESS : TODO);
                    if (total > 0 && done < total) message = (total - done) + " payment(s) still to distribute.";
                }
                default -> { // MANUAL steps
                    if (rec != null && "DONE".equals(rec.status())) { status = DONE; done = n; }
                    else if (rec != null && "NOT_APPLICABLE".equals(rec.status())) { status = NOT_APPLICABLE; done = n; }
                    else status = TODO;
                    message = evidence(d.key(), b.payMonth(), live);
                }
            }

            boolean resolved = DONE.equals(status) || NOT_APPLICABLE.equals(status);
            String lockedReason = null;
            if (!resolved && !prereqOk) {
                status = LOCKED;
                lockedReason = blockedBy;
            }
            out.add(new StepView(number, d.key(), d.title(), d.description(), d.mandatory(), d.kind().name(), status,
                    done, total, message, lockedReason, !d.mandatory() && d.kind() == Kind.MANUAL,
                    d.openPath(), rec != null ? rec.completedBy() : null, rec != null ? rec.completedAt() : null,
                    rec != null ? rec.remark() : null));
            if (!resolved && prereqOk) {
                prereqOk = false;
                blockedBy = "Finish step " + number + " (" + d.title() + ") first.";
            }
        }
        return out;
    }

    /** Distribution progress: members of the published run with a SALARY payment recorded, out of those owed pay. */
    private int[] distributionProgress(Batch b, boolean published) {
        if (!published || b.payrollRunId() == null) return new int[]{0, 0};
        Integer owed = jdbc.queryForObject("SELECT COUNT(*) FROM payroll_run_entry WHERE run_id = :r AND net_pay > 0",
                new MapSqlParameterSource("r", b.payrollRunId()), Integer.class);
        Integer paid = jdbc.queryForObject(
                "SELECT COUNT(DISTINCT d.emp_no) FROM payment_distribution d WHERE UPPER(d.earnings_type) = 'SALARY' "
              + "AND d.earning_period = :m AND d.emp_no IN (SELECT emp_no FROM payroll_run_entry WHERE run_id = :r AND net_pay > 0)",
                new MapSqlParameterSource("m", b.payMonth()).addValue("r", b.payrollRunId()), Integer.class);
        return new int[]{paid == null ? 0 : paid, owed == null ? 0 : owed};
    }

    /** A one-line "what is already there" hint for a manual step, so the person confirming has facts in front of them. */
    private String evidence(String key, String payMonth, List<String> live) {
        if (live.isEmpty()) return null;
        YearMonth ym = YearMonth.parse(payMonth);
        MapSqlParameterSource p = new MapSqlParameterSource("e", live).addValue("m", payMonth)
                .addValue("y", ym.getYear()).addValue("mo", ym.getMonthValue());
        try {
            return switch (key) {
                case OVERTIME -> count("SELECT COUNT(DISTINCT emp_no) FROM emp_overtime_calculation WHERE emp_no IN (:e) "
                        + "AND calculation_year = :y AND calculation_month = :mo "
                        + "AND is_removed = FALSE AND (COALESCE(overtime_amount, 0) > 0 OR COALESCE(paid_amount, 0) > 0)", p)
                        + " employee(s) have overtime pay calculated for this month.";
                case ALLOWANCE_DEDUCTION -> count("SELECT COUNT(*) FROM emp_allowance_deduction WHERE emp_no IN (:e) "
                        + "AND pay_month = :m AND UPPER(variable_type) IN ('ALLOWANCE', 'DEDUCTION')", p)
                        + " allowance/deduction line(s) recorded specifically for this month.";
                case LOANS_EL -> count("SELECT COUNT(*) FROM emp_loan_repayment r JOIN emp_loan l ON l.id = r.loan_id "
                        + "WHERE r.pay_month = :m AND l.emp_no IN (:e)", p) + " loan instalment(s) and "
                        + count("SELECT COUNT(*) FROM emp_el_encashment WHERE emp_no IN (:e) AND pay_month = :m "
                              + "AND payment_mode = 'PAYSLIP' AND status = 'PENDING'", p)
                        + " EL grant(s) set to be paid on this month's payslip.";
                default -> null;
            };
        } catch (RuntimeException ex) {
            log.debug("Evidence for step {} unavailable: {}", key, ex.getMessage());
            return null;
        }
    }

    private int count(String sql, MapSqlParameterSource p) {
        Integer n = jdbc.queryForObject(sql, p, Integer.class);
        return n == null ? 0 : n;
    }

    // ══════════════════════════════════════════════════════════════════════
    //  ACTIONS
    // ══════════════════════════════════════════════════════════════════════

    /** Step 2: re-aggregate every member whose summary is missing or stale. Runs in the background. */
    public int syncAttendance(long batchId, String actor) {
        Batch b = reconcile(requireBatch(batchId));
        requireUnlocked(b, ATTENDANCE_SYNC);
        YearMonth ym = YearMonth.parse(b.payMonth());
        List<String> live = store.liveMemberEmpNos(b.id());
        Map<String, String[]> sum = summaryState(ym, live);
        Set<String> stale = freshness.staleEmpNos(ym.getYear(), ym.getMonthValue());
        List<String> todo = live.stream()
                .filter(e -> !sum.containsKey(e) || (!"FINALIZED".equals(sum.get(e)[1]) && stale.contains(e))).toList();
        store.event(b.id(), ATTENDANCE_SYNC, "SYNC_STARTED", todo.size() + " employee(s)", actor);
        executor.execute(() -> {
            int ok = 0, failed = 0;
            for (String e : todo) {
                try { consolidation.consolidateForEmployee(e, ym.getYear(), ym.getMonthValue()); ok++; }
                catch (RuntimeException ex) { failed++; log.warn("Batch {} sync failed for {}: {}", batchId, e, ex.getMessage()); }
            }
            store.event(batchId, ATTENDANCE_SYNC, "SYNC_FINISHED", ok + " synced, " + failed + " failed", actor);
        });
        return todo.size();
    }

    /**
     * Step 3: finalize every member. One at a time, each in its own transaction, so one employee with an
     * open anomaly does not stop the others and the failures come back with their reasons.
     */
    public FinalizeResult finalizeAttendance(long batchId, String actor) {
        Batch b = reconcile(requireBatch(batchId));
        requireUnlocked(b, ATTENDANCE_FINALIZE);
        YearMonth ym = YearMonth.parse(b.payMonth());
        List<String> live = store.liveMemberEmpNos(b.id());
        Map<String, long[]> ids = new HashMap<>();
        Map<String, String> statuses = new HashMap<>();
        jdbc.query("SELECT emp_no, monthly_summary_id, status FROM emp_attend_monthly_summary "
                 + "WHERE summary_year = :y AND summary_month = :m AND emp_no IN (:e)",
                new MapSqlParameterSource("y", ym.getYear()).addValue("m", ym.getMonthValue()).addValue("e", live),
                rs -> { ids.put(rs.getString(1), new long[]{rs.getLong(2)}); statuses.put(rs.getString(1), rs.getString(3)); });

        int finalized = 0, already = 0;
        List<Failure> failed = new ArrayList<>();
        for (String e : live) {
            String st = statuses.get(e);
            if ("FINALIZED".equals(st)) { already++; continue; }
            if (st == null) { failed.add(new Failure(e, "No monthly summary — sync attendance first")); continue; }
            try {
                consolidation.finalizeForEmployee(ids.get(e)[0], actor);
                finalized++;
            } catch (RuntimeException ex) {
                failed.add(new Failure(e, ex.getMessage()));
            }
        }
        store.event(b.id(), ATTENDANCE_FINALIZE, "FINALIZED", finalized + " finalized, " + failed.size() + " failed", actor);
        return new FinalizeResult(finalized, already, failed);
    }

    /**
     * Step 3 undo: clear the pay items built on the chosen members' finalized attendance (overtime pay,
     * this month's allowance/deduction lines, EL grant) and revert their attendance to DRAFT. Refused
     * once a payroll run exists for the batch: the run is reverted by hand first.
     */
    public AttendanceClearAndRevertService.Result clearAndRevertAttendance(long batchId, List<String> empNos, String actor) {
        Batch b = reconcile(requireBatch(batchId));
        if (!"OPEN".equals(b.status())) {
            throw new ValidationException("A payroll run exists for this batch. Revert or discard the run first, then clear and revert attendance.");
        }
        List<String> live = store.liveMemberEmpNos(b.id());
        List<String> targets = (empNos == null || empNos.isEmpty()) ? live
                : empNos.stream().filter(live::contains).toList();
        if (targets.isEmpty()) throw new ValidationException("Select at least one employee in this batch.");
        AttendanceClearAndRevertService.Result res = clearAndRevert.clearAndRevert(b.payMonth(), targets, actor);
        store.event(b.id(), ATTENDANCE_FINALIZE, "CLEARED_AND_REVERTED",
                res.reverted() + " reverted (" + res.overtimeCleared() + " overtime, " + res.allowanceDeductionCleared()
                + " allowance/deduction, " + res.elGrantsCancelled() + " EL grant cleared), " + res.failed().size() + " refused", actor);
        return res;
    }

    /** Confirm a manual step, or mark an optional one not applicable. */
    public void completeManualStep(long batchId, String stepKey, boolean notApplicable, String remark, String actor) {
        Batch b = reconcile(requireBatch(batchId));
        Def d = ProcessSteps.def(stepKey);
        if (d == null || d.kind() != Kind.MANUAL) throw new ValidationException("That step is not confirmed by hand.");
        if (notApplicable && d.mandatory()) throw new ValidationException("'" + d.title() + "' is mandatory and cannot be skipped.");
        if (!"OPEN".equals(b.status())) throw new ValidationException("A payroll run already exists; earlier steps can no longer be changed.");
        requireUnlocked(b, stepKey);
        if (notApplicable && LOANS_EL.equals(stepKey)) {
            int due = count("SELECT COUNT(*) FROM emp_el_encashment WHERE emp_no IN (:e) AND pay_month = :m "
                          + "AND payment_mode = 'PAYSLIP' AND status = 'PENDING'",
                    new MapSqlParameterSource("e", store.liveMemberEmpNos(b.id())).addValue("m", b.payMonth()));
            if (due > 0) {
                throw new ValidationException(due + " EL grant(s) in this batch are set to be paid on " + b.payMonth()
                        + "'s payslip, so this step applies. Confirm it instead, or change those grants to be paid separately.");
            }
        }
        store.saveStepRecord(b.id(), stepKey, notApplicable ? "NOT_APPLICABLE" : "DONE", remark, actor);
        store.event(b.id(), stepKey, notApplicable ? "MARKED_NOT_APPLICABLE" : "CONFIRMED", remark, actor);
    }

    /** Reopen a manual step (only while no run exists), e.g. because deductions were changed after confirming. */
    public void reopenManualStep(long batchId, String stepKey, String actor) {
        Batch b = reconcile(requireBatch(batchId));
        Def d = ProcessSteps.def(stepKey);
        if (d == null || d.kind() != Kind.MANUAL) throw new ValidationException("That step is not confirmed by hand.");
        if (!"OPEN".equals(b.status())) throw new ValidationException("A payroll run already exists; earlier steps can no longer be reopened.");
        store.deleteStepRecord(b.id(), stepKey);
        store.event(b.id(), stepKey, "REOPENED", null, actor);
    }

    /** Step 9: create and compute the payroll run for exactly this batch's employees. */
    public PayrollRunResponse createRun(long batchId, String actor) {
        Batch b = reconcile(requireBatch(batchId));
        if (!"OPEN".equals(b.status())) throw new ValidationException("A payroll run already exists for this batch.");
        requireUnlocked(b, RUN_PAYROLL);

        List<String> live = store.liveMemberEmpNos(b.id());
        // One last full check: things outside attendance (bank, salary setup) may have changed since Step 1.
        ReadinessService.Report r = readinessService.run(b.payMonth(), live);
        if (!r.clear()) {
            throw new ValidationException("The batch is no longer clear to run: " + r.blockedEmployees()
                    + " employee(s) have problems (" + r.blockersByArea() + "). Fix them or hold them back, then try again.");
        }

        PayrollRunRequest req = new PayrollRunRequest();
        req.setPayMonth(b.payMonth());
        req.setEmpIds(live);
        req.setRemarks("Batch #" + b.id() + ": " + b.name());
        PayrollRunResponse run = runService.createRun(req, actor);          // committed on return
        store.setRun(b.id(), run.getId(), "RUN_CREATED", actor);
        store.event(b.id(), RUN_PAYROLL, "RUN_CREATED", "run #" + run.getId() + " for " + live.size() + " employee(s)", actor);
        runService.computeRunAsync(run.getId(), live, b.payMonth());
        return run;
    }

    /** Step 10. The run service enforces that the approver is not the person who ran payroll. */
    public PayrollRunResponse approve(long batchId, String actor) {
        Batch b = reconcile(requireBatch(batchId));
        requireUnlocked(b, APPROVE);
        PayrollRunResponse res = runService.approveRun(b.payrollRunId(), actor);
        store.event(b.id(), APPROVE, "APPROVED", "run #" + b.payrollRunId(), actor);
        return res;
    }

    /** Back to "computed" so it can be corrected, while nothing has been published. */
    public PayrollRunResponse unapprove(long batchId, String reason, String actor) {
        Batch b = reconcile(requireBatch(batchId));
        if (b.payrollRunId() == null) throw new ValidationException("There is no payroll run.");
        PayrollRunResponse res = runService.unapproveRun(b.payrollRunId(), actor, reason);
        store.event(b.id(), APPROVE, "UNAPPROVED", reason, actor);
        return res;
    }

    /** Throw the run away (DRAFT / COMPUTED only) and reopen the batch for changes. */
    public PayrollRunResponse discardRun(long batchId, String reason, String actor) {
        Batch b = reconcile(requireBatch(batchId));
        if (b.payrollRunId() == null) throw new ValidationException("There is no payroll run.");
        PayrollRunResponse res = runService.discardRun(b.payrollRunId(), actor, reason);
        store.event(b.id(), RUN_PAYROLL, "RUN_DISCARDED", reason, actor);
        reconcile(requireBatch(batchId));
        return res;
    }

    /** Step 11. */
    public PayrollRunResponse publish(long batchId, String actor) {
        Batch b = reconcile(requireBatch(batchId));
        requireUnlocked(b, PUBLISH);
        PayrollRunResponse res = runService.startPublish(b.payrollRunId());
        runService.publishRunAsync(b.payrollRunId(), actor);
        store.event(b.id(), PUBLISH, "PUBLISH_STARTED", "run #" + b.payrollRunId(), actor);
        return res;
    }

    /** After Step 12: the batch is finished. */
    public void close(long batchId, String actor) {
        Batch b = reconcile(requireBatch(batchId));
        if ("CLOSED".equals(b.status())) return;
        BatchView v = view(batchId);
        StepView last = v.steps().get(v.steps().size() - 1);
        if (!DONE.equals(last.status())) {
            throw new ValidationException("Finish '" + last.title() + "' before closing the batch.");
        }
        store.close(b.id(), actor);
        store.event(b.id(), null, "BATCH_CLOSED", null, actor);
    }

    // ══════════════════════════════════════════════════════════════════════
    //  helpers
    // ══════════════════════════════════════════════════════════════════════

    private void requireUnlocked(Batch b, String stepKey) {
        List<String> live = store.liveMemberEmpNos(b.id());
        RunInfo run = runInfo(b.payrollRunId());
        for (StepView s : evaluate(b, live, run)) {
            if (s.key().equals(stepKey)) {
                if (LOCKED.equals(s.status())) throw new ValidationException(s.lockedReason());
                return;
            }
        }
    }

    /** If the batch's run has been reverted / failed / discarded, the batch is open for changes again. */
    private Batch reconcile(Batch b) {
        if (b.payrollRunId() == null) return b;
        RunInfo run = runInfo(b.payrollRunId());
        if (run == null || !LIVE_RUN.contains(run.status())) {
            if (!"CLOSED".equals(b.status()) && !"CANCELLED".equals(b.status())) {
                store.setRun(b.id(), null, "OPEN", "system");
                store.event(b.id(), RUN_PAYROLL, "RUN_ENDED",
                        "run #" + b.payrollRunId() + " is " + (run == null ? "gone" : run.status()) + "; batch reopened", "system");
                return store.findBatch(b.id()).orElse(b);
            }
        }
        return b;
    }

    private RunInfo runInfo(Long runId) {
        if (runId == null) return null;
        List<RunInfo> r = jdbc.query("SELECT r.id, r.status, COALESCE(r.approved_by, r.approved_by_support), "
                        + "COALESCE(r.triggered_by, r.triggered_by_support) FROM payroll_run r WHERE r.id = :id",
                new MapSqlParameterSource("id", runId),
                (rs, i) -> new RunInfo(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)));
        return r.isEmpty() ? null : r.get(0);
    }

    private Map<String, String[]> summaryState(YearMonth ym, List<String> empNos) {
        Map<String, String[]> out = new HashMap<>();
        for (int i = 0; i < empNos.size(); i += 1000) {
            jdbc.query("SELECT emp_no, monthly_summary_id, status FROM emp_attend_monthly_summary "
                     + "WHERE summary_year = :y AND summary_month = :m AND emp_no IN (:e)",
                    new MapSqlParameterSource("y", ym.getYear()).addValue("m", ym.getMonthValue())
                            .addValue("e", empNos.subList(i, Math.min(i + 1000, empNos.size()))),
                    rs -> { out.put(rs.getString(1), new String[]{rs.getString(2), rs.getString(3)}); });
        }
        return out;
    }

    private Map<String, String> names(List<String> empNos) {
        Map<String, String> out = new HashMap<>();
        for (int i = 0; i < empNos.size(); i += 1000) {
            jdbc.query("SELECT emp_no, emp_name FROM emp_master WHERE emp_no IN (:e)",
                    new MapSqlParameterSource("e", empNos.subList(i, Math.min(i + 1000, empNos.size()))),
                    rs -> { out.put(rs.getString(1), rs.getString(2)); });
        }
        return out;
    }

    private Batch requireBatch(long id) {
        return store.findBatch(id).orElseThrow(() -> new ResourceNotFoundException("PayrollBatch", "id", id));
    }

    private static YearMonth parseMonth(String payMonth) {
        try { return YearMonth.parse(payMonth); }
        catch (RuntimeException ex) { throw new ValidationException("Pay month must be YYYY-MM."); }
    }

    /** For the controller: which months/employees an old page may still act on. */
    public Set<String> employeesInLiveBatches(String payMonth, Collection<String> empNos) {
        return store.liveBatchOf(payMonth, empNos).keySet();
    }
}
