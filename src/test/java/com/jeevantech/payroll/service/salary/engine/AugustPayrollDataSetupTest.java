package com.jeevantech.payroll.service.salary.engine;

import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendMonthlySummaryRepository;
import com.jeevantech.payroll.service.attendance.AttendanceProcessingService;
import com.jeevantech.payroll.service.attendance.MonthlyAttendanceConsolidationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * <h1>Prepares August 2026 so the salary engine can be exercised end-to-end</h1>
 *
 * <p>This is a <b>data-setup utility</b>, not an assertion of business behaviour. It is separate from
 * {@code SalaryEngineStagingIntegrationTest} (which is read-only) precisely because it WRITES:
 * it processes daily attendance, consolidates the month, and finalizes it.</p>
 *
 * <p><b>Scoped deliberately narrow.</b> It only touches employees who actually have an active salary
 * assignment — two of them on staging. Processing 595 employees × 31 days would be slow and would
 * churn far more attendance data than validating a salary formula requires.</p>
 *
 * <p>Guarded by an explicit opt-in environment variable on top of the database check, because
 * finalizing attendance is a state change that should never happen as a side effect of running the
 * test suite:</p>
 *
 * <pre>
 *   set -a &amp;&amp; . ./.env &amp;&amp; set +a
 *   PAYROLL_SETUP_AUGUST=true ./mvnw test -Dtest=AugustPayrollDataSetupTest
 * </pre>
 *
 * <p>Re-runnable: consolidation is idempotent, and a month that is already FINALIZED is left alone
 * rather than being unfinalized and redone.</p>
 */
@SpringBootTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@EnabledIfEnvironmentVariable(named = "PAYROLL_SETUP_AUGUST", matches = "true",
        disabledReason = "Writes attendance data. Set PAYROLL_SETUP_AUGUST=true to opt in.")
@DisplayName("Setup — process and finalize August 2026 attendance for assigned employees")
class AugustPayrollDataSetupTest {

    private static final YearMonth PAY_MONTH = YearMonth.of(2026, 8);
    private static final String ACTOR = "salary-engine-validation";

    @Autowired private AttendanceProcessingService attendanceProcessingService;
    @Autowired private MonthlyAttendanceConsolidationService consolidationService;
    @Autowired private EmpSalaryAssignmentRepository salaryAssignmentRepository;
    @Autowired private EmpAttendMonthlySummaryRepository monthlySummaryRepository;
    @Autowired private com.jeevantech.payroll.repository.employee.EmpMasterRepository empMasterRepository;
    @Autowired private com.jeevantech.payroll.repository.tams.EmpAttendDecideStagingRepository decideStagingRepository;
    @Autowired private com.jeevantech.payroll.service.attendance.AttendanceDecideService decideService;

    /** The employees worth preparing: those that can actually produce a payslip. */
    private List<String> targetEmpNos() {
        List<String> allActive = empMasterRepository.findEmpNosByStatus("ACTIVE");
        return salaryAssignmentRepository.findEmpNosWithActiveAssignment(allActive, "ACTIVE")
                .stream().distinct().toList();
    }

    @Test
    @Order(1)
    @DisplayName("process every day of August for the assigned employees")
    void processDailyAttendance() {
        List<String> targets = targetEmpNos();
        assertFalse(targets.isEmpty(),
                "No employee has an active salary assignment, so there is nothing to prepare.");
        System.out.println("[setup] preparing " + targets.size() + " employee(s): " + targets);

        LocalDate start = PAY_MONTH.atDay(1);
        LocalDate end   = PAY_MONTH.atEndOfMonth();

        int processed = 0;
        int failed = 0;
        for (String empNo : targets) {
            for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
                // processEmployeeDateQuiet creates the daily summary and applies WEEK_OFF / HOLIDAY /
                // LEAVE overrides, and marks ABSENT where there is no punch — which is what makes
                // the salary engine's "absence is the residual" rule sound.
                if (attendanceProcessingService.processEmployeeDateQuiet(empNo, d)) processed++;
                else failed++;
            }
        }
        System.out.println("[setup] daily attendance: processed=" + processed + " failed=" + failed);
        assertTrue(processed > 0, "no attendance days were processed");
    }

    @Test
    @Order(2)
    @DisplayName("consolidate August into a monthly summary")
    void consolidateMonth() {
        for (String empNo : targetEmpNos()) {
            try {
                EmpAttendMonthlySummary m = consolidationService.consolidateForEmployee(
                        empNo, PAY_MONTH.getYear(), PAY_MONTH.getMonthValue());
                System.out.printf(
                        "[setup] %-8s present=%-6s weekOff=%-3s holiday=%-3s holidayWorked=%-3s "
                        + "leave=%-5s absent=%-6s lop=%-6s status=%s%n",
                        empNo, m.getPresentDays(), m.getWeekOffDays(), m.getHolidayDays(),
                        m.getHolidayWorkedDays(), m.getLeaveDays(), m.getAbsentDays(),
                        m.getLopDays(), m.getStatus());
            } catch (com.jeevantech.payroll.exception.ValidationException alreadyFinal) {
                // Idempotent by design: a FINALIZED month is not silently redone.
                System.out.println("[setup] " + empNo + " already finalized — left as is");
            }
        }
    }

    @Test
    @Order(3)
    @DisplayName("approve the pending attendance review flags, as HR would")
    void approvePendingFlags() {
        List<String> targets = targetEmpNos();

        // The reprocessed month raises ordinary review flags — EARLY_OUT, LATE_IN,
        // OT_ABOVE_THRESHOLD — because the recorded punches sit slightly inside the shift window
        // (shift 08:45-17:45, punches 08:24-17:33, so a 12-minute early exit). These are not
        // anomalies in the LOP sense; they are items an HR user signs off before the month closes,
        // and the monthly summary cannot be FINALIZED until they are.
        //
        // Approving KEEPS THE RECORDED VALUES AS-IS and marks them resolved, which is the faithful
        // action here: the punches are believed, nothing is edited. This deliberately goes through
        // the real decide service rather than updating rows directly, so the same workflow HR uses
        // is the one exercised.
        List<Long> pending = decideStagingRepository.findAll().stream()
                .filter(d -> d.getEmployee() != null && targets.contains(d.getEmployee().getEmpNo()))
                .filter(d -> "PENDING".equalsIgnoreCase(String.valueOf(d.getDecision())))
                .map(d -> d.getDecideId())
                .toList();

        if (pending.isEmpty()) {
            System.out.println("[setup] no pending attendance flags to approve");
            return;
        }
        System.out.println("[setup] approving " + pending.size() + " pending attendance flag(s)");
        decideService.bulkApprove(pending, "Approved for salary-engine validation — punches accepted as recorded.");
    }

    @Test
    @Order(4)
    @DisplayName("finalize August so payroll's hard gate is satisfied")
    void finalizeMonth() {
        for (String empNo : targetEmpNos()) {
            Optional<EmpAttendMonthlySummary> opt = monthlySummaryRepository
                    .findByEmployee_EmpNoAndSummaryYearAndSummaryMonth(
                            empNo, PAY_MONTH.getYear(), PAY_MONTH.getMonthValue());
            if (opt.isEmpty()) {
                System.out.println("[setup] " + empNo + " has no monthly summary — skipped");
                continue;
            }
            EmpAttendMonthlySummary m = opt.get();
            if ("FINALIZED".equals(m.getStatus())) {
                System.out.println("[setup] " + empNo + " already FINALIZED");
                continue;
            }
            consolidationService.finalizeForEmployee(m.getMonthlySummaryId(), ACTOR);
            System.out.println("[setup] " + empNo + " FINALIZED");
        }

        // The whole point of this setup: the payroll gate must now pass for these employees.
        List<String> targets = targetEmpNos();
        var finalized = consolidationService.findFinalizedForPayroll(
                targets, PAY_MONTH.getYear(), PAY_MONTH.getMonthValue());
        assertEquals(targets.size(), finalized.size(),
                "every target employee must be finalized, or the payroll gate will still block");
        System.out.println("[setup] gate satisfied for " + finalized.size() + " employee(s)");
    }
}
