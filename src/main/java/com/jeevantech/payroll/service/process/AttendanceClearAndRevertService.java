package com.jeevantech.payroll.service.process;

import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.salary.EmpOvertimeCalculationRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunRepository;
import com.jeevantech.payroll.repository.tams.EmpElEncashmentRepository;
import com.jeevantech.payroll.service.attendance.EarnedLeaveService;
import com.jeevantech.payroll.service.attendance.MonthlyAttendanceConsolidationService;
import com.jeevantech.payroll.service.process.ProcessViews.Failure;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * "Clear and revert": removes the pay items built on a month's finalized attendance, then reverts the
 * attendance to DRAFT, so HR can correct it and finalize again.
 *
 * <p>What is cleared (the same list {@link AttendanceRevertGuard} refuses on): overtime pay, the
 * month's allowance/deduction lines, and the month's EL grant.</p>
 *
 * <p><b>A payroll run is never cleared.</b> If the employee is in a live run, that employee is refused
 * and the run has to be reverted by hand first.</p>
 *
 * <p>Each employee is its own transaction: clearing and reverting succeed or fail together, and one
 * employee's refusal does not stop the others.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AttendanceClearAndRevertService {

    public record Cleared(int overtime, int allowanceDeduction, int elGrants) {}
    public record Result(int reverted, List<Failure> failed, int overtimeCleared, int allowanceDeductionCleared,
                         int elGrantsCancelled) {}

    private final NamedParameterJdbcTemplate jdbc;
    private final PlatformTransactionManager txManager;
    private final PayrollRunRepository payrollRunRepository;
    private final EmpElEncashmentRepository encashmentRepository;
    private final EmpOvertimeCalculationRepository overtimeRepository;
    private final EarnedLeaveService earnedLeaveService;
    private final MonthlyAttendanceConsolidationService consolidation;
    private final PayrollProcessPolicy policy;

    public Result clearAndRevert(String payMonth, List<String> empNos, String actor) {
        YearMonth ym = YearMonth.parse(payMonth);
        int reverted = 0, ot = 0, ad = 0, el = 0;
        List<Failure> failed = new ArrayList<>();
        TransactionTemplate tx = new TransactionTemplate(txManager);

        for (String empNo : empNos) {
            try {
                Cleared c = tx.execute(status -> clearAndRevertOne(empNo, ym, actor));
                reverted++;
                ot += c.overtime();
                ad += c.allowanceDeduction();
                el += c.elGrants();
            } catch (RuntimeException ex) {
                failed.add(new Failure(empNo, ex.getMessage()));
            }
        }
        return new Result(reverted, failed, ot, ad, el);
    }

    private Cleared clearAndRevertOne(String empNo, YearMonth ym, String actor) {
        String payMonth = ym.toString();
        Long summaryId = null;
        String summaryStatus = null;
        var rows = jdbc.queryForList(
                "SELECT monthly_summary_id, status FROM emp_attend_monthly_summary "
              + "WHERE emp_no = :e AND summary_year = :y AND summary_month = :m",
                new MapSqlParameterSource("e", empNo).addValue("y", ym.getYear()).addValue("m", ym.getMonthValue()));
        if (!rows.isEmpty()) {
            summaryId = ((Number) rows.get(0).get("monthly_summary_id")).longValue();
            summaryStatus = (String) rows.get(0).get("status");
        }
        if (summaryId == null || !"FINALIZED".equals(summaryStatus)) {
            throw new ValidationException("Attendance for " + payMonth + " is not finalized; nothing to revert.");
        }
        if (payrollRunRepository.existsActiveEntryForEmployee(payMonth, empNo)) {
            throw new ValidationException("Employee is in a payroll run for " + payMonth
                    + ". Revert the payroll run first, then clear and revert the attendance.");
        }

        MapSqlParameterSource p = new MapSqlParameterSource("e", empNo).addValue("y", ym.getYear())
                .addValue("mo", ym.getMonthValue()).addValue("m", payMonth);

        // EL grant first: cancelGrant refuses a paid one, which must stop the whole employee.
        int el = 0;
        var grant = encashmentRepository.findLive(empNo, payMonth);
        if (grant.isPresent()) {
            earnedLeaveService.cancelGrant(grant.get().getId());
            el = 1;
        }
        var otRows = overtimeRepository.findByCalculationYearAndCalculationMonthAndEmployee_EmpNoIn(
                ym.getYear(), ym.getMonthValue(), List.of(empNo));
        overtimeRepository.deleteAll(otRows);
        overtimeRepository.flush();
        int ad = jdbc.update("DELETE FROM emp_allowance_deduction WHERE emp_no = :e AND pay_month = :m", p);

        // Anything the cleared items left behind is refused by the normal revert path.
        consolidation.unfinalizeForEmployee(summaryId, actor);

        log.warn("CLEAR_AND_REVERT emp={} month={} by={} : overtime={}, allowanceDeduction={}, elGrants={}",
                empNo, payMonth, actor, otRows.size(), ad, el);
        return new Cleared(otRows.size(), ad, el);
    }
}
