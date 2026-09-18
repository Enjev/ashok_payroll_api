package com.jeevantech.payroll.service.salary.engine;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.service.salary.SalaryCalculationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * <h1>Wiring verification against the real staging database</h1>
 *
 * <p>The golden tests ({@code SalaryFormulaGoldenTest}) prove the <em>arithmetic</em> is right with
 * no database at all. This test proves the <em>wiring</em> is right: that real master data, real
 * attendance and real salary assignments flow into the engine correctly, and that the gates behave.</p>
 *
 * <p><b>Requires a database.</b> It is skipped unless {@code SPRING_DATASOURCE_PASSWORD} is present
 * in the environment, so a normal {@code mvn test} on a machine with no database still passes rather
 * than reporting a spurious failure. To run it:</p>
 *
 * <pre>
 *   set -a &amp;&amp; . ./.env &amp;&amp; set +a
 *   ./mvnw test -Dtest=SalaryEngineStagingIntegrationTest
 * </pre>
 *
 * <p>It is deliberately <b>read-only</b> — it computes but never persists a payroll run, so it can
 * be run against staging safely and repeatedly.</p>
 */
@SpringBootTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@EnabledIfEnvironmentVariable(named = "SPRING_DATASOURCE_PASSWORD", matches = ".+",
        disabledReason = "Needs a live database; set SPRING_DATASOURCE_PASSWORD to enable.")
@DisplayName("Salary engine — wiring verification against the live staging database")
class SalaryEngineStagingIntegrationTest {

    @Autowired private BenefitNormsResolver benefitNormsResolver;
    @Autowired private SalaryCalculationService salaryCalculationService;
    @Autowired private EmpMasterRepository empMasterRepository;
    @Autowired private com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository salaryAssignmentRepository;

    private static final YearMonth PAY_MONTH = YearMonth.of(2026, 8);

    // ═════════════════════════════════════════════════════════════════════════
    //  1. Effective-dated norms resolution
    // ═════════════════════════════════════════════════════════════════════════

    @Test
    @Order(1)
    @DisplayName("PF norms resolve from the database with the reference values")
    void pfNormsResolve() {
        Optional<BenefitNormsSnapshot> pf = benefitNormsResolver.pf(PAY_MONTH.atDay(1));
        assertTrue(pf.isPresent(),
                "No PF norms effective on or before " + PAY_MONTH.atDay(1) + ". Seed them in "
                + "Payroll Settings > Benefits Norms — payroll cannot run without them.");

        BenefitNormsSnapshot n = pf.get();
        assertEquals(0, n.ceilingLimit().compareTo(new BigDecimal("15000")), "PF ceiling");
        assertEquals(0, n.employeeContribution().compareTo(new BigDecimal("12")), "employee PF %");
        assertEquals(0, n.employerEps().compareTo(new BigDecimal("8.33")), "EPS %");
        assertEquals(0, n.minimumLimit().compareTo(BigDecimal.ZERO),
                "PF has no floor — minimum_limit must be 0, which is why the old eligibility gate was dead logic");
    }

    @Test
    @Order(2)
    @DisplayName("ESI norms resolve independently of PF, with their own effective date")
    void esiNormsResolve() {
        Optional<BenefitNormsSnapshot> esi = benefitNormsResolver.esi(PAY_MONTH.atDay(1));
        assertTrue(esi.isPresent(), "No ESI norms effective on or before " + PAY_MONTH.atDay(1));

        BenefitNormsSnapshot n = esi.get();
        assertEquals(0, n.ceilingLimit().compareTo(new BigDecimal("21000")), "ESI ceiling");
        assertEquals(0, n.employeeContribution().compareTo(new BigDecimal("0.75")), "employee ESI %");
        assertEquals(0, n.employerContribution().compareTo(new BigDecimal("3.25")), "employer ESI %");
        assertEquals(0, n.employerEps().compareTo(BigDecimal.ZERO),
                "ESI has no EPS component — those fields are PF-only and must never be summed for ESI");
        assertEquals(0, n.edli().compareTo(BigDecimal.ZERO), "ESI has no EDLI component");
    }

    @Test
    @Order(3)
    @DisplayName("the two benefits have DIFFERENT effective dates, which is why 'latest active' was broken")
    void normsAreIndependentlyDated() {
        LocalDate pfFrom  = benefitNormsResolver.pf(PAY_MONTH.atDay(1)).orElseThrow().effectiveFrom();
        LocalDate esiFrom = benefitNormsResolver.esi(PAY_MONTH.atDay(1)).orElseThrow().effectiveFrom();

        assertNotEquals(pfFrom, esiFrom,
                "PF and ESI are on independent timelines (2020-08-01 and 2019-07-01). A single "
                + "'latest active norms' lookup cannot serve both correctly — which is the defect "
                + "the effective-dated resolver replaces.");
    }

    @Test
    @Order(4)
    @DisplayName("a retro month resolves the norms that applied THEN, not today's")
    void retroMonthResolvesHistoricalNorms() {
        // Before either row's effective date, nothing should resolve — proving the lookup is
        // genuinely date-bounded rather than always returning the newest row.
        assertTrue(benefitNormsResolver.pf(LocalDate.of(2019, 1, 1)).isEmpty(),
                "PF is effective 2020-08-01, so a Jan-2019 run must find no PF norms rather than "
                + "silently applying today's rates");
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  2. The engine over real employees
    // ═════════════════════════════════════════════════════════════════════════

    @Test
    @Order(5)
    @DisplayName("the eligibility gate reports actionable detail instead of failing mid-run")
    void eligibilityGateReportsDetail() {
        var eligibility = salaryCalculationService.checkEligibility(
                PAY_MONTH.toString(), null, "FULL_RUN");

        assertNotNull(eligibility);
        assertEquals(PAY_MONTH.toString(), eligibility.getPayMonth());
        assertTrue(eligibility.getEmployeeCount() > 0, "staging should have active employees");
        assertTrue(eligibility.isBenefitNormsConfigured(),
                "norms were just verified as resolvable, so this must be true");

        // Whatever the answer, it must be EXPLAINED. That is the whole point of the gate: the UI
        // never presents an action that will fail, and never shows a bare 'blocked'.
        if (!eligibility.isCanRun()) {
            assertNotNull(eligibility.getBlockingReason(),
                    "a blocked run must always say why, in a sentence someone can act on");
            assertFalse(eligibility.getBlockingReason().isBlank());
            System.out.println("[eligibility] BLOCKED: " + eligibility.getBlockingReason());
            System.out.println("[eligibility] attendance not finalized: "
                    + eligibility.getAttendanceNotFinalized().size() + " employee(s)");
        } else {
            System.out.println("[eligibility] payroll CAN run for " + PAY_MONTH);
        }
        System.out.println("[eligibility] missing salary assignment: "
                + eligibility.getMissingSalaryAssignment().size());
        System.out.println("[eligibility] missing benefit detail:  "
                + eligibility.getMissingBenefitDetail().size());
        System.out.println("[eligibility] PF norms w.e.f "  + eligibility.getPfNormsEffectiveFrom()
                + " | ESI norms w.e.f " + eligibility.getEsiNormsEffectiveFrom());
    }

    @Test
    @Order(6)
    @DisplayName("a production run SKIPS employees without finalized attendance — it does not block everyone")
    void productionRunSkipsUnfinalizedRatherThanBlocking() {
        List<String> empNos = someActiveEmployees(25);
        assertFalse(empNos.isEmpty(), "staging should have active employees");

        // This used to THROW, aborting the entire run because a single employee was awaiting
        // attendance approval. Two problems with that: operationally a month always has a few
        // stragglers and the rest of the workforce should still get paid; and technically, throwing
        // inside a read-only transaction marked it rollback-only, so the request then failed on
        // commit with an HTTP 500 whenever a selection mixed finalized and unfinalized employees.
        SalaryCalculationService.SalaryCalculationContext ctx =
                salaryCalculationService.buildContext(empNos, PAY_MONTH.toString(), PAY_MONTH, true);

        assertNotNull(ctx, "a production context must build, not throw");

        int finalized = ctx.monthlyAttendanceByEmp.size();
        int skipped   = ctx.skippedWithReason.size();
        System.out.println("[gate] production: finalized=" + finalized + " skipped=" + skipped
                + " of " + empNos.size());

        // Every employee is accounted for: either usable attendance, or a recorded skip reason.
        assertEquals(empNos.size(), finalized + skipped,
                "every employee must either have finalized attendance or a recorded skip reason");

        // A production run must never silently fall back to DRAFT records.
        assertFalse(ctx.isPreviewMode, "a production run must not use draft attendance");
        assertTrue(ctx.draftAttendanceEmpNos.isEmpty(),
                "no employee may be computed from draft attendance in a production run");

        // And every skip must explain itself.
        ctx.skippedWithReason.forEach((emp, reason) -> {
            assertNotNull(reason, emp + ": a skip must carry a reason");
            assertFalse(reason.isBlank(), emp + ": a skip reason must not be blank");
        });
    }

    @Test
    @Order(7)
    @DisplayName("preview mode falls back to draft attendance and FLAGS that it did")
    void previewFallsBackAndFlagsIt() {
        List<String> empNos = someActiveEmployees(25);

        SalaryCalculationService.SalaryCalculationContext ctx =
                salaryCalculationService.buildContext(empNos, PAY_MONTH.toString(), PAY_MONTH, false);

        assertNotNull(ctx.pfNorms,  "PF norms must be loaded into the context");
        assertNotNull(ctx.esiNorms, "ESI norms must be loaded into the context");
        assertFalse(ctx.employeeByEmpNo.isEmpty(), "employees must be bulk-loaded, not fetched per-employee");

        System.out.println("[preview] draftAttendance=" + ctx.isPreviewMode
                + " | employees=" + ctx.employeeByEmpNo.size()
                + " | assignments=" + ctx.activeAssignmentByEmp.size()
                + " | benefitDetails=" + ctx.benefitDetailByEmp.size()
                + " | calcSettings=" + ctx.calcSettingByCategory.size());
    }

    @Test
    @Order(8)
    @DisplayName("real employees compute end-to-end, and every skip is explained")
    void computesRealEmployeesOrExplainsEverySkip() {
        List<String> empNos = someActiveEmployees(25);

        SalaryCalculationService.SalaryCalculationContext ctx =
                salaryCalculationService.buildContext(empNos, PAY_MONTH.toString(), PAY_MONTH, false);

        int computed = 0;
        for (String empNo : empNos) {
            EmpMaster emp = ctx.employeeByEmpNo.get(empNo);
            if (emp == null) continue;
            var entry = salaryCalculationService.computeForEmployee(
                    emp, PAY_MONTH.toString(), PAY_MONTH, null, ctx);
            if (entry == null) continue;
            computed++;

            // ── Invariants that must hold for EVERY real employee ──
            assertNotNull(entry.getNetPay(), empNo + ": net pay must be computed");
            assertNotNull(entry.getPfBase(), empNo + ": PF base must be recorded as provenance");
            assertNotNull(entry.getEsiBase(), empNo + ": ESI base must be recorded as provenance");
            assertNotNull(entry.getSalaryType(), empNo + ": salary type must be recorded");
            assertTrue(entry.getAbsentDays().signum() >= 0,
                    empNo + ": absent days is a derived residual and can never be negative");
            assertEquals(0, entry.getNetPay().stripTrailingZeros().scale() <= 0 ? 0 : 1,
                    empNo + ": net pay must be a whole rupee amount, not paise");
            assertTrue(entry.getPfEps().add(entry.getPfEpf()).compareTo(entry.getPfEmployee()) == 0
                            || entry.getPfEmployee().signum() == 0,
                    empNo + ": EPS + EPF must equal the 12% remitted (or both be zero when not PF-eligible)");

            if (computed <= 3) {
                System.out.printf(
                        "[compute] %-10s type=%-7s D=%-3s P=%-6s f=%-9s gross=%-11s pfBase=%-10s "
                        + "esiBase=%-10s PF=%-6s ESI=%-5s net=%s%n",
                        empNo, entry.getSalaryType(), entry.getDenominatorDays(), entry.getPaidWeight(),
                        entry.getProrationFactor(), entry.getGrossEarnings(), entry.getPfBase(),
                        entry.getEsiBase(), entry.getPfEmployee(), entry.getEsiEmployee(), entry.getNetPay());
            }
        }

        System.out.println("[compute] computed=" + computed + " skipped=" + ctx.skippedWithReason.size());
        ctx.skippedWithReason.forEach((k, v) -> System.out.println("[skip] " + k + " — " + v));

        // Every employee is either computed or skipped WITH A REASON. Nothing disappears silently —
        // that is the property this asserts, not a particular success count (staging data may
        // legitimately have employees without assignments or benefit details).
        assertEquals(empNos.size(), computed + ctx.skippedWithReason.size(),
                "every employee must be either computed or skipped with a recorded reason");
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  3. The full path on employees that actually have a salary assignment
    // ═════════════════════════════════════════════════════════════════════════

    @Test
    @Order(9)
    @DisplayName("employees WITH a salary assignment compute through the real component flags")
    void computesAssignedEmployeesThroughRealFlags() {
        List<String> assigned = salaryAssignmentRepository
                .findActiveForPayroll(someActiveEmployees(1000), "ACTIVE")
                .stream()
                .map(a -> a.getEmployee().getEmpNo())
                .distinct()
                .toList();

        if (assigned.isEmpty()) {
            System.out.println("[assigned] SKIPPED — no active salary assignments exist in this database. "
                    + "Create one to exercise the full path.");
            return;
        }
        System.out.println("[assigned] employees with an active assignment: " + assigned);

        SalaryCalculationService.SalaryCalculationContext ctx =
                salaryCalculationService.buildContext(assigned, PAY_MONTH.toString(), PAY_MONTH, false);

        assertFalse(ctx.salaryTypeLookup.isEmpty(),
                "the SALARY_TYPE lookup must be loaded — it is the authoritative fallback for the "
                + "salary type when master_salary_calculation_settings has no row");

        for (String empNo : assigned) {
            EmpMaster emp = ctx.employeeByEmpNo.get(empNo);
            if (emp == null) continue;

            var entry = salaryCalculationService.computeForEmployee(
                    emp, PAY_MONTH.toString(), PAY_MONTH, null, ctx);

            if (entry == null) {
                System.out.println("[assigned] " + empNo + " skipped — " + ctx.skippedWithReason.get(empNo));
                continue;
            }

            System.out.printf(
                    "[assigned] %-8s type=%-7s calc=%-18s D=%-3s P=%-6s f=%-9s gross=%-10s%n"
                  + "           pfBase=%-9s esiBase=%-9s PF=%-5s EPS=%-5s EPF=%-4s ESI=%-4s esiEmpr=%-4s net=%s%n",
                    empNo, entry.getSalaryType(), entry.getCalculationType(),
                    entry.getDenominatorDays(), entry.getPaidWeight(), entry.getProrationFactor(),
                    entry.getGrossEarnings(), entry.getPfBase(), entry.getEsiBase(),
                    entry.getPfEmployee(), entry.getPfEps(), entry.getPfEpf(),
                    entry.getEsiEmployee(), entry.getEsiEmployer(), entry.getNetPay());
            if (entry.getComputationNotes() != null) {
                System.out.println("           notes: " + entry.getComputationNotes().replace("\n", " | "));
            }

            // ── The flag-driven bases are the whole point: verify WA is excluded from both ──
            // Staging's Worker category is BASIC(pf,esi) DA(pf,esi) HRA(esi) WA(neither) SI(esi).
            assertTrue(entry.getPfBase().compareTo(entry.getEsiBase()) <= 0,
                    empNo + ": the PF base (BASIC+DA) must never exceed the ESI base "
                    + "(BASIC+DA+HRA+SI+incentive)");
            assertTrue(entry.getEsiBase().compareTo(entry.getGrossEarnings()) <= 0,
                    empNo + ": the ESI base must be <= gross, because WA is in the gross but in "
                    + "neither statutory base");

            // ── DAILY must have no denominator; MONTHLY must have one ──
            if ("DAILY".equals(entry.getSalaryType())) {
                assertEquals(0, entry.getDenominatorDays(),
                        empNo + ": a daily wage has no denominator — the factor is a day count");
                // For DAILY the paid weight is worked + holiday + 2*holidayWorked + paidLeave,
                // with NO week-off term. Verify by reconstructing it from the stored buckets.
                BigDecimal expectedDailyWeight = entry.getWorkedDays()
                        .add(entry.getHolidayDays())
                        .add(entry.getHolidayWorkedDays().multiply(new BigDecimal("2")))
                        .add(entry.getPaidLeaveDays());
                assertEquals(0, entry.getPaidWeight().compareTo(expectedDailyWeight),
                        empNo + ": week-offs must NOT be paid for a daily worker — paid weight "
                        + entry.getPaidWeight() + " should equal " + expectedDailyWeight
                        + " (week-off days present: " + entry.getWeekOffDays() + ")");
            } else {
                assertTrue(entry.getDenominatorDays() > 0,
                        empNo + ": a monthly salary must have a positive denominator");
            }

            // ── Whole-rupee statutory figures, per the confirmed rounding policy ──
            assertEquals(0, entry.getNetPay().stripTrailingZeros().scale(),
                    empNo + ": net pay must be whole rupees");
            assertTrue(entry.getPfEmployee().stripTrailingZeros().scale() <= 0,
                    empNo + ": PF must be whole rupees for the EPFO challan");
            assertTrue(entry.getEsiEmployee().stripTrailingZeros().scale() <= 0,
                    empNo + ": ESI must be whole rupees for the ESIC challan");
        }
    }

    private List<String> someActiveEmployees(int n) {
        return empMasterRepository.findByStatus("ACTIVE", PageRequest.of(0, n))
                .getContent().stream()
                .map(EmpMaster::getEmpNo)
                .toList();
    }
}
