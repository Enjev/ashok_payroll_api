package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import com.jeevantech.payroll.entity.tams.EmpElEncashment;
import com.jeevantech.payroll.entity.tams.EmpElLedger;
import com.jeevantech.payroll.entity.tams.EmpElOpening;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.tams.EmpAttendMonthlySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpElEncashmentRepository;
import com.jeevantech.payroll.repository.tams.EmpElLedgerRepository;
import com.jeevantech.payroll.repository.tams.EmpElOpeningRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

/**
 * The monthly Earned Leave ledger.
 *
 * <p>EL is separate from the leave-balance module. Each finalized attendance month adds one row per
 * employee ({@link EmpElLedger}); reverting that month removes it. The rows form a chain, so every
 * write goes through {@link #recompute}, which walks the chain from the imported opening and rewrites
 * the opening/closing columns. Posting, reversing and editing the opening therefore can never leave
 * the chain inconsistent.</p>
 *
 * <p>Rules: 1 EL per 20 worked days, remainder carried. EL accrues into the balance from day one, but
 * is only <em>eligible</em> (visible and grantable) once cumulative worked days since joining reach
 * {@value #ELIGIBILITY_DAYS}. On crossing, everything earned so far unlocks at once.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ElLedgerService {

    public static final BigDecimal EL_FACTOR = BigDecimal.valueOf(20);
    public static final int ELIGIBILITY_DAYS = 240;
    private static final BigDecimal ELIGIBILITY = BigDecimal.valueOf(ELIGIBILITY_DAYS);

    private final EmpElLedgerRepository ledgerRepository;
    private final EmpElOpeningRepository openingRepository;
    private final EmpElEncashmentRepository encashmentRepository;
    private final EmpAttendMonthlySummaryRepository monthlySummaryRepository;

    /** Longest range one backfill may cover: enough for a cut-over catch-up, small enough to stay one transaction. */
    static final int MAX_BACKFILL_MONTHS = 36;

    // ── Worked days for one month ────────────────────────────────────────────

    /**
     * Days that count towards EL for a month: present, on-duty, half-days and worked holidays.
     * Carried over unchanged from the old yearly calculation so existing figures stay comparable.
     */
    public static BigDecimal monthWorkedDays(EmpAttendMonthlySummary s) {
        if (s == null) return BigDecimal.ZERO;
        BigDecimal present = nz(s.getPresentDays());
        BigDecimal onDuty = nz(s.getOnDutyDays());
        BigDecimal holidayWorked = s.getHolidayWorkedDays() != null
                ? BigDecimal.valueOf(s.getHolidayWorkedDays()) : BigDecimal.ZERO;
        BigDecimal halfDay = s.getHalfDayCount() != null
                ? BigDecimal.valueOf(s.getHalfDayCount()).multiply(new BigDecimal("0.5")) : BigDecimal.ZERO;

        // presentDays from consolidation already includes on-duty and half-days; older rows may not.
        if (present.compareTo(onDuty.add(halfDay)) >= 0) {
            return present.add(holidayWorked);
        }
        return present.add(onDuty).add(holidayWorked).add(halfDay);
    }

    // ── Chain maths (pure, unit-tested) ──────────────────────────────────────

    /**
     * Rewrites the opening/closing columns of {@code rows} (oldest first) from the opening position.
     *
     * @param encashedByMonthIndex live grants keyed by {@code year*12+month}
     * @throws ValidationException if any month would close with a negative EL balance
     */
    public static void recompute(EmpElOpening opening, List<EmpElLedger> rows,
                                 Map<Integer, BigDecimal> encashedByMonthIndex) {
        BigDecimal cum = opening != null ? nz(opening.getOpeningWorkedDays()) : BigDecimal.ZERO;
        BigDecimal rem = opening != null ? nz(opening.getOpeningRemainingDays()) : BigDecimal.ZERO;
        BigDecimal bal = opening != null ? nz(opening.getOpeningElBalance()) : BigDecimal.ZERO;
        boolean wasEligible = cum.compareTo(ELIGIBILITY) >= 0;

        for (EmpElLedger r : rows) {
            BigDecimal worked = nz(r.getMonthWorkedDays());
            BigDecimal pool = rem.add(worked);
            BigDecimal earned = pool.divide(EL_FACTOR, 0, RoundingMode.FLOOR);
            BigDecimal closingRem = pool.subtract(earned.multiply(EL_FACTOR));
            BigDecimal encashed = encashedByMonthIndex.getOrDefault(r.monthIndex(), BigDecimal.ZERO);
            BigDecimal closingBal = bal.add(earned).subtract(encashed);
            if (closingBal.signum() < 0) {
                throw new ValidationException(String.format(
                        "EL balance would go negative in %d-%02d (balance %s, earned %s, encashed %s).",
                        r.getLedgerYear(), r.getLedgerMonth(), bal.toPlainString(),
                        earned.toPlainString(), encashed.toPlainString()));
            }
            BigDecimal closingCum = cum.add(worked);
            boolean eligible = closingCum.compareTo(ELIGIBILITY) >= 0;

            r.setOpeningCumWorkedDays(cum);
            r.setClosingCumWorkedDays(closingCum);
            r.setOpeningRemainingDays(rem);
            r.setEarnedElDays(earned);
            r.setClosingRemainingDays(closingRem);
            r.setOpeningBalance(bal);
            r.setEncashedDays(encashed);
            r.setClosingBalance(closingBal);
            r.setIsEligible(eligible);
            r.setBecameEligible(eligible && !wasEligible);

            cum = closingCum;
            rem = closingRem;
            bal = closingBal;
            wasEligible = eligible;
        }
    }

    // ── Posting (attendance finalize) ────────────────────────────────────────

    @Transactional
    public void postMonth(EmpAttendMonthlySummary summary) {
        postMonths(List.of(summary));
    }

    /**
     * Posts finalized months in bulk: a handful of queries for the whole batch, however many
     * employees. Months on or before an employee's imported cut-over are skipped, because the old
     * system owns them.
     */
    @Transactional
    public int postMonths(Collection<EmpAttendMonthlySummary> summaries) {
        if (summaries == null || summaries.isEmpty()) return 0;
        List<String> empNos = summaries.stream().map(s -> s.getEmployee().getEmpNo()).distinct().toList();

        Map<String, EmpElOpening> openings = openingRepository.findByEmployee_EmpNoIn(empNos).stream()
                .collect(Collectors.toMap(o -> o.getEmployee().getEmpNo(), o -> o));
        Map<String, List<EmpElLedger>> rowsByEmp = ledgerRepository.findAllForEmployees(empNos).stream()
                .collect(Collectors.groupingBy(l -> l.getEmployee().getEmpNo(), LinkedHashMap::new, Collectors.toList()));
        Map<String, Map<Integer, BigDecimal>> grants = liveGrantsByEmployee(empNos);

        Set<String> touched = new LinkedHashSet<>();
        for (EmpAttendMonthlySummary s : summaries) {
            String empNo = s.getEmployee().getEmpNo();
            int idx = s.getSummaryYear() * 12 + s.getSummaryMonth();
            EmpElOpening opening = openings.get(empNo);
            if (opening != null && idx <= monthIndex(opening.getAsOfMonth())) continue;

            List<EmpElLedger> rows = rowsByEmp.computeIfAbsent(empNo, k -> new ArrayList<>());
            EmpElLedger row = rows.stream().filter(r -> r.monthIndex() == idx).findFirst().orElse(null);
            if (row == null) {
                row = EmpElLedger.builder().employee(s.getEmployee())
                        .ledgerYear(s.getSummaryYear()).ledgerMonth(s.getSummaryMonth()).build();
                rows.add(row);
                rows.sort(Comparator.comparingInt(EmpElLedger::monthIndex));
            }
            row.setMonthlySummaryId(s.getMonthlySummaryId());
            row.setMonthWorkedDays(monthWorkedDays(s));
            touched.add(empNo);
        }

        List<EmpElLedger> toSave = new ArrayList<>();
        for (String empNo : touched) {
            List<EmpElLedger> rows = rowsByEmp.get(empNo);
            recompute(openings.get(empNo), rows, grants.getOrDefault(empNo, Map.of()));
            toSave.addAll(rows);
        }
        ledgerRepository.saveAll(toSave);
        log.info("EL ledger posted for {} employee(s)", touched.size());
        return touched.size();
    }

    // ── Backfill (months finalized before EL existed, or before the openings were loaded) ───────────

    /**
     * What a backfill did.
     *
     * @param employeesWithoutOpening employees posted from a zero start because no opening values
     *                                have been imported for them. Import the openings (it can be done
     *                                afterwards; the ledger is rebuilt) or their balances are too low.
     * @param emptyMonths             months in the range with no finalized attendance at all
     */
    public record BackfillResult(int months, int summaries, int employees,
                                 int employeesWithoutOpening, List<String> emptyMonths) { }

    /**
     * Posts ledger rows from the attendance that is already FINALIZED for {@code from..to}.
     *
     * <p>Finalizing posts a month by itself, so this is only for months finalized before the EL
     * ledger existed. It never touches attendance or payroll. It is safe to repeat: existing rows
     * are updated in place, months up to an employee's cut-over are skipped, and the whole chain is
     * recomputed so a month posted late lands in the right order.</p>
     */
    @Transactional
    public BackfillResult backfill(java.time.YearMonth from, java.time.YearMonth to) {
        if (from.isAfter(to)) {
            throw new ValidationException("The 'from' month must not be after the 'to' month.");
        }
        int months = (to.getYear() - from.getYear()) * 12 + (to.getMonthValue() - from.getMonthValue()) + 1;
        if (months > MAX_BACKFILL_MONTHS) {
            throw new ValidationException("Backfill at most " + MAX_BACKFILL_MONTHS + " months at a time.");
        }

        List<EmpAttendMonthlySummary> all = new ArrayList<>();
        List<String> emptyMonths = new ArrayList<>();
        for (java.time.YearMonth ym = from; !ym.isAfter(to); ym = ym.plusMonths(1)) {
            List<EmpAttendMonthlySummary> finalized =
                    monthlySummaryRepository.findFinalizedByYearAndMonth(ym.getYear(), ym.getMonthValue());
            if (finalized.isEmpty()) emptyMonths.add(ym.toString());
            all.addAll(finalized);
        }

        int employees = postMonths(all);

        Set<String> empNos = all.stream().map(s -> s.getEmployee().getEmpNo()).collect(Collectors.toSet());
        int withOpening = empNos.isEmpty() ? 0 : openingRepository.findByEmployee_EmpNoIn(empNos).size();
        log.info("EL backfill {}..{}: {} summaries, {} employee(s) posted, {} without an opening",
                from, to, all.size(), employees, empNos.size() - withOpening);
        return new BackfillResult(months, all.size(), employees, empNos.size() - withOpening, emptyMonths);
    }

    // ── Reversing (attendance unfinalize) ────────────────────────────────────

    /**
     * Removes the month's ledger row. Refused while a later month exists (it was built on this one)
     * or while an EL grant is attached to this pay month (it would be paid against a balance that
     * no longer exists).
     */
    @Transactional
    public void reverseMonth(EmpAttendMonthlySummary summary) {
        String empNo = summary.getEmployee().getEmpNo();
        int year = summary.getSummaryYear();
        int month = summary.getSummaryMonth();
        EmpElLedger row = ledgerRepository
                .findByEmployee_EmpNoAndLedgerYearAndLedgerMonth(empNo, year, month).orElse(null);
        if (row == null) return;   // before cut-over, or never posted

        if (!ledgerRepository.findAfter(empNo, row.monthIndex()).isEmpty()) {
            throw new ValidationException("Cannot revert " + payMonth(year, month) + ": EL has already been "
                    + "calculated for a later month for employee [" + empNo + "]. Revert the later months first.");
        }
        if (encashmentRepository.findLive(empNo, payMonth(year, month)).isPresent()) {
            throw new ValidationException("Cannot revert " + payMonth(year, month) + ": an EL grant exists "
                    + "for employee [" + empNo + "] in this month. Cancel the EL grant first.");
        }
        ledgerRepository.delete(row);
        log.info("EL ledger row reversed for emp={} {}", empNo, payMonth(year, month));
    }

    // ── Rebuild (opening edit, grant, cancel) ────────────────────────────────

    /** Re-walks the employee's whole chain. Throws, rolling the caller back, if a balance goes negative. */
    @Transactional
    public List<EmpElLedger> rebuild(String empNo) {
        EmpElOpening opening = openingRepository.findByEmployee_EmpNo(empNo).orElse(null);
        List<EmpElLedger> rows = ledgerRepository.findAllForEmployee(empNo);
        recompute(opening, rows, liveGrantsByEmployee(List.of(empNo)).getOrDefault(empNo, Map.of()));
        return ledgerRepository.saveAll(rows);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private Map<String, Map<Integer, BigDecimal>> liveGrantsByEmployee(Collection<String> empNos) {
        Map<String, Map<Integer, BigDecimal>> out = new HashMap<>();
        for (EmpElEncashment g : encashmentRepository.findLiveForEmployees(empNos)) {
            out.computeIfAbsent(g.getEmployee().getEmpNo(), k -> new HashMap<>())
               .merge(monthIndex(g.getPayMonth()), g.getDays(), BigDecimal::add);
        }
        return out;
    }

    /** {@code 'YYYY-MM'} to {@code year*12+month}. */
    public static int monthIndex(String yyyyMm) {
        try {
            String[] p = yyyyMm.split("-");
            return Integer.parseInt(p[0]) * 12 + Integer.parseInt(p[1]);
        } catch (RuntimeException e) {
            throw new ValidationException("Invalid month '" + yyyyMm + "', expected YYYY-MM.");
        }
    }

    public static String payMonth(int year, int month) {
        return String.format("%04d-%02d", year, month);
    }

    /** The inverse of {@link #monthIndex(String)}: {@code year*12+month} back to {@code 'YYYY-MM'}. */
    public static String payMonthOf(int monthIndex) {
        int year = (monthIndex - 1) / 12;
        return payMonth(year, monthIndex - year * 12);
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
}
