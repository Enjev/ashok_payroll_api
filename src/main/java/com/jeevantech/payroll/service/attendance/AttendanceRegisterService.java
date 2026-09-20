package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.response.tams.AttendanceRegisterResponse;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * <h1>Builds the attendance register: every employee, every day, with punch times</h1>
 *
 * <p>Answers "who was here on which day, and when did they come and go" for a date range — the
 * report HR needs to justify a month's attendance to an auditor or to an employee who disputes
 * their pay.</p>
 *
 * <h2>What it reads, and what it deliberately does not</h2>
 *
 * <p>Everything comes from {@code emp_attend_daily_summary}: the day's status, its earliest IN and
 * its latest OUT, as the attendance engine recorded them. Raw punches are NOT re-interpreted here.
 * That matters: the monthly summary that payroll was finalized on was built from these same daily
 * rows, so a register built from raw punches could show a different story than the one the employee
 * was actually paid for. The register and the payslip must agree, and the only way to guarantee
 * that is to read the same source.</p>
 *
 * <h2>Day codes</h2>
 *
 * <pre>
 *   P   Present               HD  Half day
 *   A   Absent                WO  Week off
 *   NH  National holiday      HW  Holiday worked
 *   L   Leave                 OD  On duty
 *   AN  Anomaly (uninterpretable punches — absent with LOP, and blocks salary)
 *   -   no attendance record for that day at all
 * </pre>
 *
 * <p>"No record" is kept distinct from "absent" on purpose. An employee with no row for a day has
 * not been judged absent — attendance was simply never processed for that day. Collapsing the two
 * would silently turn an unprocessed day into an unpaid one on a report people act on.</p>
 *
 * <h2>Printed day codes</h2>
 *
 * <p>The PDF reproduces the mill's pre-existing paper register, whose vocabulary is not quite the
 * application's: a present day is a tick-like {@code X} and a day with nothing recorded is an
 * EMPTY box. Every cell therefore carries a second code for print — see
 * {@link AttendanceRegisterResponse.DayCell#getPrintCode()} and {@link #printCodeFor(String)}.</p>
 *
 * <pre>
 *   engine status              app code   printed
 *   PRESENT                    P          X        tick-equivalent, as on the paper
 *   PRESENT (onDutyMins &gt; 0)   OD         OD
 *   WEEK_OFF                   WO         WO       as on the paper
 *   (no row for the day)       -          (blank)  an empty box, as on the paper
 *   HALF_DAY                   HD         HD
 *   HALF_DAY_LEAVE             HDL        HDL
 *   HALF_DAY_ON_DUTY           HDO        HDO
 *   HALF_DAY_PERMISSION        HDP        HDP
 *   ABSENT                     A          A
 *   HOLIDAY                    NH         NH
 *   HOLIDAY_WORKED             HW         HW
 *   LEAVE                      L          L
 *   ON_DUTY                    OD         OD
 *   ANOMALY                    AN         AN
 *   anything unrecognised      raw        first 3 chars of the raw status
 * </pre>
 *
 * <p>The application code is NOT overwritten with the printed one. The JSON API, the CSV and the
 * on-screen legend all speak {@code P}, and a client that started receiving {@code X} — or an
 * empty string where it expected {@code "-"} — would break for the sake of a PDF's wording.</p>
 *
 * <h2>Cost</h2>
 *
 * <p>Three queries total, regardless of how many employees or days are requested: one for the
 * attendance cells, one for employee identity, one for the company name. Both of the first two are
 * flat column projections, so a 600-employee month moves ~18,000 small rows in a single result set
 * rather than triggering per-row lazy loads.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceRegisterService {

    private final EmpAttendDailySummaryRepository dailyRepository;
    private final EmpMasterRepository empMasterRepository;
    private final MasterCompanyRepository companyRepository;

    /** Hard ceiling on the window. Guards against a typo'd year turning into a decade-wide scan. */
    private static final long MAX_DAYS = 366;

    // 12-hour with a meridiem, because the register is read on the floor and "14:00" is not.
    // inTime/outTime are display strings only — nothing parses them back.
    private static final DateTimeFormatter TIME  = DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter DAY   = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);
    // "September-2026" — the heading the mill's paper register has always carried.
    private static final DateTimeFormatter PAPER_MONTH =
            DateTimeFormatter.ofPattern("MMMM-yyyy", Locale.ENGLISH);

    private static final Map<String, String> LEGEND = new LinkedHashMap<>();
    static {
        LEGEND.put("P",  "Present");
        LEGEND.put("HD", "Half day");
        LEGEND.put("A",  "Absent");
        LEGEND.put("WO", "Week off");
        LEGEND.put("NH", "National / declared holiday");
        LEGEND.put("HW", "Holiday worked");
        LEGEND.put("L",  "Leave");
        LEGEND.put("OD", "On duty");
        // Kept short enough to sit in a one-line legend strip. The consequence (absent with LOP,
        // salary blocked) is spelled out in the report's footnote instead of here, so a nine-item
        // legend does not overflow the page width.
        LEGEND.put("AN", "Anomaly — punches could not be interpreted");
        LEGEND.put("-",  "No attendance record");
    }

    /**
     * @param empNos when null or empty, every ACTIVE employee is included ("export all")
     */
    @Transactional(readOnly = true)
    public AttendanceRegisterResponse build(LocalDate fromDate, LocalDate toDate, List<String> empNos) {
        validate(fromDate, toDate);

        boolean allEmployees = empNos == null || empNos.isEmpty();

        // ── 1. The day axis. Built from the range, which is what makes 28/29/30/31-day months
        //       and arbitrary ranges all work without any month-length arithmetic.
        List<LocalDate> days = new ArrayList<>();
        for (LocalDate d = fromDate; !d.isAfter(toDate); d = d.plusDays(1)) days.add(d);

        // ── 2. Attendance cells, one flat query.
        List<Object[]> cells = allEmployees
                ? dailyRepository.findRegisterCellsForAll(fromDate, toDate)
                : dailyRepository.findRegisterCellsForEmployees(empNos, fromDate, toDate);

        // empNo -> date -> cell
        Map<String, Map<LocalDate, AttendanceRegisterResponse.DayCell>> byEmp = new LinkedHashMap<>();
        for (Object[] r : cells) {
            String empNo   = (String) r[0];
            LocalDate date = (LocalDate) r[1];
            byEmp.computeIfAbsent(empNo, k -> new HashMap<>())
                 .put(date, toCell(date, r));
        }

        // ── 3. Which employees the report covers.
        //
        // For an explicit selection this is the REQUESTED list, not the list that happens to have
        // attendance. An employee with no rows must still appear — as a row of dashes — otherwise
        // "no data" looks identical to "not asked for", and a missing employee is exactly what
        // someone running this report needs to notice.
        List<String> targetEmpNos = allEmployees
                ? new ArrayList<>(new LinkedHashSet<>(byEmp.keySet()))
                : empNos.stream().distinct().toList();

        Map<String, String[]> identity = loadIdentity(targetEmpNos, allEmployees);

        List<AttendanceRegisterResponse.EmployeeRow> rows = new ArrayList<>();
        List<String> noData = new ArrayList<>();

        for (String empNo : targetEmpNos) {
            Map<LocalDate, AttendanceRegisterResponse.DayCell> found =
                    byEmp.getOrDefault(empNo, Map.of());
            if (found.isEmpty()) noData.add(empNo);

            List<AttendanceRegisterResponse.DayCell> rowCells = new ArrayList<>(days.size());
            for (LocalDate d : days) {
                rowCells.add(found.getOrDefault(d, blankCell(d)));
            }

            String[] id = identity.getOrDefault(empNo, new String[]{empNo, "", ""});
            rows.add(withTotals(AttendanceRegisterResponse.EmployeeRow.builder()
                    .empNo(empNo)
                    .empName(id[0])
                    .department(id[1])
                    .designation(id[2])
                    .cells(rowCells)
                    .build()));
        }

        rows.sort((a, b) -> a.getEmpNo().compareTo(b.getEmpNo()));

        if (!noData.isEmpty()) {
            log.info("Attendance register {} to {}: {} of {} employee(s) had no attendance rows.",
                    fromDate, toDate, noData.size(), targetEmpNos.size());
        }

        return AttendanceRegisterResponse.builder()
                .fromDate(fromDate)
                .toDate(toDate)
                .periodLabel(periodLabel(fromDate, toDate))
                .paperPeriodLabel(paperPeriodLabel(fromDate, toDate))
                .companyName(companyRepository.findAll().stream()
                        .findFirst().map(c -> c.getCompanyName()).orElse(""))
                .days(days)
                .dayLabels(days.stream().map(d -> String.valueOf(d.getDayOfMonth())).toList())
                .dayOfWeek(days.stream()
                        .map(d -> d.getDayOfWeek()
                                .getDisplayName(TextStyle.SHORT, Locale.ENGLISH).substring(0, 1))
                        .toList())
                .employees(rows)
                .legend(LEGEND)
                .employeesWithNoData(noData)
                .build();
    }

    // ── cell mapping ──────────────────────────────────────────────────────────────────────────────

    private AttendanceRegisterResponse.DayCell toCell(LocalDate date, Object[] r) {
        String status       = r[2] == null ? "" : String.valueOf(r[2]);
        LocalTime firstIn   = (LocalTime) r[3];
        LocalTime lastOut   = (LocalTime) r[4];
        BigDecimal hours    = (BigDecimal) r[5];
        Integer otMins      = (Integer) r[6];
        Integer onDutyMins  = (Integer) r[8];

        String code = codeFor(status, onDutyMins);
        return AttendanceRegisterResponse.DayCell.builder()
                .date(date)
                .code(code)
                .printCode(printCodeFor(code))
                .inTime(firstIn == null ? "" : firstIn.format(TIME))
                .outTime(lastOut == null ? "" : lastOut.format(TIME))
                .workHours(hours == null ? "" : hours.stripTrailingZeros().toPlainString())
                .noRecord(false)
                .build();
    }

    private AttendanceRegisterResponse.DayCell blankCell(LocalDate date) {
        return AttendanceRegisterResponse.DayCell.builder()
                .date(date).code("-").printCode(printCodeFor("-"))
                .inTime("").outTime("").workHours("").noRecord(true).build();
    }

    /**
     * Maps the engine's status to a register code.
     *
     * <p>On-duty is checked FIRST for a present day: an employee marked present because they were
     * on company business elsewhere has no meaningful punch pair, and showing them as a plain "P"
     * with blank times reads as a data error rather than as on-duty.</p>
     */
    private String codeFor(String status, Integer onDutyMins) {
        String s = status == null ? "" : status.trim().toUpperCase(Locale.ENGLISH);
        boolean onDuty = onDutyMins != null && onDutyMins > 0;
        return switch (s) {
            case "PRESENT"        -> onDuty ? "OD" : "P";
            case "HALF_DAY"       -> "HD";
            // The HD prefix keeps the four half-day codes readable as one family in a ~74px cell.
            // These used to fall through to the default branch and print the raw status name, which
            // overflowed the column.
            case "HALF_DAY_LEAVE"       -> "HDL";
            case "HALF_DAY_ON_DUTY"     -> "HDO";
            case "HALF_DAY_PERMISSION"  -> "HDP";
            case "ABSENT"         -> "A";
            case "WEEK_OFF"       -> "WO";
            case "HOLIDAY"        -> "NH";
            case "HOLIDAY_WORKED" -> "HW";
            case "LEAVE"          -> "L";
            // Real and consequential: consolidation counts an anomaly as absent-with-LOP, and the
            // salary engine refuses to pay an employee with an unresolved anomaly in the period.
            // Abbreviated because the on-screen day cells are ~74px wide.
            case "ANOMALY"        -> "AN";
            case "ON_DUTY"        -> "OD";
            case ""               -> "-";
            // An unrecognised status is surfaced as-is rather than silently bucketed. A new status
            // added to the engine should look odd on the report, not quietly become "absent".
            default               -> s;
        };
    }

    /**
     * Translates an application day code into the code the PRINTED register carries.
     *
     * <p>Only three codes actually differ, and each for a reason that comes from the paper rather
     * than from the data:</p>
     *
     * <ul>
     *   <li>{@code P} prints as {@code X}. The paper register is filled in by hand with a tick-like
     *       cross, and the column that totals them is headed "Sum(X)". Printing {@code P} under a
     *       heading that says X invites the reader to wonder whether they are the same thing.</li>
     *   <li>{@code -} (no record) prints as BLANK. An empty box is how the paper says "this day has
     *       not been filled in yet", which is exactly what no-record means, and it is visually
     *       distinct from an {@code A} at a glance across 31 narrow columns — where a dash is easy
     *       to mistake for a cell border.</li>
     *   <li>An unrecognised engine status is clipped to three characters. It still prints, so a new
     *       status looks odd rather than vanishing, but it cannot blow the column width out and
     *       wreck the alignment of every row on the page.</li>
     * </ul>
     *
     * <p>Everything else keeps the app's own short code, so the printed grid and the on-screen
     * legend agree and nobody has to learn a second vocabulary. All codes are at most three
     * characters, which is what a ~6mm day column can hold at the grid's font size.</p>
     */
    private String printCodeFor(String code) {
        if (code == null || code.isBlank()) return "";
        return switch (code) {
            case "P" -> "X";
            case "-" -> "";
            case "HD", "HDL", "HDO", "HDP", "A", "WO", "NH", "HW", "L", "OD", "AN" -> code;
            default  -> code.length() > 3 ? code.substring(0, 3) : code;
        };
    }

    /** Half-day codes, all of which contribute 0.5 to the printed Sum(X) column. */
    private static final Set<String> HALF_DAY_CODES = Set.of("HD", "HDL", "HDO", "HDP");

    // ── totals ────────────────────────────────────────────────────────────────────────────────────

    private AttendanceRegisterResponse.EmployeeRow withTotals(
            AttendanceRegisterResponse.EmployeeRow row) {

        BigDecimal present = BigDecimal.ZERO, half = BigDecimal.ZERO, absent = BigDecimal.ZERO,
                weekOff = BigDecimal.ZERO, holiday = BigDecimal.ZERO, holWorked = BigDecimal.ZERO,
                leave = BigDecimal.ZERO, onDuty = BigDecimal.ZERO, anomaly = BigDecimal.ZERO,
                noRec = BigDecimal.ZERO, hours = BigDecimal.ZERO;

        for (AttendanceRegisterResponse.DayCell c : row.getCells()) {
            switch (c.getCode()) {
                case "P"  -> present   = present.add(BigDecimal.ONE);
                case "HD" -> half      = half.add(BigDecimal.ONE);
                case "A"  -> absent    = absent.add(BigDecimal.ONE);
                case "WO" -> weekOff   = weekOff.add(BigDecimal.ONE);
                case "NH" -> holiday   = holiday.add(BigDecimal.ONE);
                case "HW" -> holWorked = holWorked.add(BigDecimal.ONE);
                case "L"  -> leave     = leave.add(BigDecimal.ONE);
                case "OD" -> onDuty    = onDuty.add(BigDecimal.ONE);
                case "AN" -> anomaly   = anomaly.add(BigDecimal.ONE);
                case "-"  -> noRec     = noRec.add(BigDecimal.ONE);
                default   -> { /* unrecognised status: counted in no bucket, still shown in its cell */ }
            }
            if (c.getWorkHours() != null && !c.getWorkHours().isBlank()) {
                hours = hours.add(new BigDecimal(c.getWorkHours()));
            }
        }

        row.setPresentDays(present);
        row.setHalfDays(half);
        row.setAbsentDays(absent);
        row.setWeekOffDays(weekOff);
        row.setHolidayDays(holiday);
        row.setHolidayWorkedDays(holWorked);
        row.setLeaveDays(leave);
        row.setOnDutyDays(onDuty);
        row.setAnomalyDays(anomaly);
        row.setNoRecordDays(noRec);
        row.setTotalWorkHours(hours);
        row.setTotalOvertimeHours(BigDecimal.ZERO);

        // Days service was actually rendered. Week offs, holidays and leave are deliberately NOT
        // added: whether those are paid depends on salary type (monthly staff are paid for week
        // offs, daily-wage workers are not), and this service reads attendance only — it cannot see
        // salary type and so has no business implying a pay outcome. Their counts are reported
        // separately above. See AttendanceRegisterResponse.EmployeeRow#attendedDays.
        row.setAttendedDays(present
                .add(half.multiply(new BigDecimal("0.5")))
                .add(holWorked).add(onDuty));

        row.setSumPresentDays(sumOfPrintedX(row));
        return row;
    }

    /**
     * The printed register's {@code Sum(X)} column, scaled to two decimals.
     *
     * <p>Counted from what is PRINTED in the row ({@link
     * AttendanceRegisterResponse.DayCell#getPrintCode()}), not from the bucket totals above. The
     * column is headed "Sum(X)" and the way anyone checks it is by counting the X's along the row,
     * so it has to be derived from the same thing they are counting. A half day contributes 0.5,
     * which is the whole reason the column is printed with decimals at all — a register of only
     * whole days would not need them.</p>
     *
     * <p>Scaled rather than stripped: the paper prints {@code 14.00}, and {@code 14} in a column of
     * {@code 14.00}s reads as a different kind of number.</p>
     */
    private BigDecimal sumOfPrintedX(AttendanceRegisterResponse.EmployeeRow row) {
        BigDecimal sum = BigDecimal.ZERO;
        for (AttendanceRegisterResponse.DayCell c : row.getCells()) {
            if ("X".equals(c.getPrintCode())) {
                sum = sum.add(BigDecimal.ONE);
            } else if (HALF_DAY_CODES.contains(c.getPrintCode())) {
                sum = sum.add(new BigDecimal("0.5"));
            }
        }
        return sum.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    // ── identity ──────────────────────────────────────────────────────────────────────────────────

    /** empNo -> [displayName, department, designation] */
    private Map<String, String[]> loadIdentity(List<String> empNos, boolean allActive) {
        List<Object[]> rows = allActive
                ? empMasterRepository.findIdentityRowsByStatus("ACTIVE")
                : (empNos.isEmpty() ? List.of() : empMasterRepository.findIdentityRowsByEmpNos(empNos));

        Map<String, String[]> out = new HashMap<>();
        for (Object[] r : rows) {
            String name = String.join(" ", java.util.stream.Stream.of(r[1], r[2], r[3])
                    .filter(java.util.Objects::nonNull)
                    .map(String::valueOf)
                    .filter(v -> !v.isBlank())
                    .toList());
            out.put((String) r[0], new String[]{
                    name,
                    r[4] == null ? "" : String.valueOf(r[4]),
                    r[5] == null ? "" : String.valueOf(r[5])});
        }
        return out;
    }

    // ── validation ────────────────────────────────────────────────────────────────────────────────

    private void validate(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new ValidationException("Both fromDate and toDate are required.");
        }
        if (to.isBefore(from)) {
            throw new ValidationException("toDate cannot be before fromDate.");
        }
        long span = ChronoUnit.DAYS.between(from, to) + 1;
        if (span > MAX_DAYS) {
            throw new ValidationException(
                    "The register covers at most " + MAX_DAYS + " days; " + span + " were requested. "
                    + "Narrow the range — most likely the year is wrong.");
        }
    }

    /** "August 2026" for a whole calendar month, an explicit range otherwise. */
    private String periodLabel(LocalDate from, LocalDate to) {
        return isWholeMonth(from, to) ? from.format(MONTH)
                                      : from.format(DAY) + " to " + to.format(DAY);
    }

    /**
     * "September-2026" for a whole calendar month, the same explicit range as {@link
     * #periodLabel(LocalDate, LocalDate)} otherwise.
     *
     * <p>The hyphen is not a typo: it is what the heading of the register this PDF replaces reads,
     * and the people who check the printed one against the old one notice.</p>
     */
    private String paperPeriodLabel(LocalDate from, LocalDate to) {
        return isWholeMonth(from, to) ? from.format(PAPER_MONTH)
                                      : from.format(DAY) + " to " + to.format(DAY);
    }

    private boolean isWholeMonth(LocalDate from, LocalDate to) {
        return from.getDayOfMonth() == 1
                && to.equals(from.withDayOfMonth(from.lengthOfMonth()))
                && from.getMonth() == to.getMonth()
                && from.getYear() == to.getYear();
    }

    /** Column count a caller can expect, exposed for tests and for CSV headers. */
    public Set<String> legendCodes() {
        return LEGEND.keySet();
    }
}
