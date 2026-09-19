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

        return AttendanceRegisterResponse.DayCell.builder()
                .date(date)
                .code(codeFor(status, onDutyMins))
                .inTime(firstIn == null ? "" : firstIn.format(TIME))
                .outTime(lastOut == null ? "" : lastOut.format(TIME))
                .workHours(hours == null ? "" : hours.stripTrailingZeros().toPlainString())
                .noRecord(false)
                .build();
    }

    private AttendanceRegisterResponse.DayCell blankCell(LocalDate date) {
        return AttendanceRegisterResponse.DayCell.builder()
                .date(date).code("-").inTime("").outTime("").workHours("").noRecord(true).build();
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
        return row;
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
        boolean wholeMonth = from.getDayOfMonth() == 1
                && to.equals(from.withDayOfMonth(from.lengthOfMonth()))
                && from.getMonth() == to.getMonth()
                && from.getYear() == to.getYear();
        return wholeMonth ? from.format(MONTH) : from.format(DAY) + " to " + to.format(DAY);
    }

    /** Column count a caller can expect, exposed for tests and for CSV headers. */
    public Set<String> legendCodes() {
        return LEGEND.keySet();
    }
}
