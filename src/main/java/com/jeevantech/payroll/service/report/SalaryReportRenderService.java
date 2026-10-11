package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.SalaryReportResponse;
import com.jeevantech.payroll.dto.response.salary.SalaryAbstractResponse;
import com.jeevantech.payroll.dto.response.tams.AttendanceRegisterResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.math.BigDecimal;
import java.util.List;

/**
 * <h1>Renders the salary abstract and the attendance register to PDF and CSV</h1>
 *
 * <p>Pure presentation. Both inputs arrive fully computed, so this class contains no aggregation,
 * no lookups and no arithmetic beyond formatting — which is what lets the printed report be trusted
 * to say exactly what the JSON said.</p>
 *
 * <h2>Why CSV and not XLSX</h2>
 *
 * <p>CSV needs no library, opens directly in Excel, and cannot silently mangle a value the way a
 * generated spreadsheet can. The one real hazard is Excel reinterpreting text that looks like a
 * number or a date — an employee number with leading zeros, or a time like "08:24". Those are
 * written so Excel leaves them alone; see {@link #csvCell}.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SalaryReportRenderService {

    private static final String ABSTRACT_TEMPLATE = "reports/salary-abstract";
    private static final String SALARY_REPORT_TEMPLATE = "reports/salary-report";
    private static final String REGISTER_TEMPLATE = "reports/attendance-register";
    private static final String REGISTER_DETAILED_TEMPLATE = "reports/attendance-register-detailed";

    private final SpringTemplateEngine templateEngine;
    private final ReportRenderer reportRenderer;

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  Salary abstract
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    public byte[] abstractPdf(SalaryAbstractResponse data) {
        Context ctx = new Context();
        ctx.setVariable("a", data);
        return reportRenderer.renderToPdf(templateEngine.process(ABSTRACT_TEMPLATE, ctx), List.of());
    }

    /**
     * The abstract as CSV, with the same fixed columns and order as the PDF.
     */
    public String abstractCsv(SalaryAbstractResponse a) {
        StringBuilder sb = new StringBuilder();

        sb.append(csvCell(a.getCompanyName())).append('\n');
        sb.append(csvCell("Salary Abstract - " + a.getGroupBy() + "-wise for " + a.getPayMonthLabel()))
          .append('\n').append('\n');

        sb.append(String.join(",", List.of(
                "S.No.", groupHeader(a), "No. of Persons", "Basic", "DA", "HRA", "WA", "SI",
                "Gross Salary", "Attendance Incentive", "PF (Employee Cont.)", "ESI (Employee Cont.)",
                "Mess", "Bus", "Advance", "Other Incentive", "Other Dedn", "Net Paid",
                "ESI (Employer Cont.)", "PF (Employer Cont. + EPS)", "Cost To Company")
                .stream().map(this::csvCell).toList())).append('\n');

        int n = 1;
        for (SalaryAbstractResponse.Row r : a.getRows()) {
            sb.append(abstractCsvRow(r, String.valueOf(n++))).append('\n');
        }
        sb.append(abstractCsvRow(a.getGrandTotal(), "")).append('\n');

        if (a.isHasLineTotalMismatch()) {
            sb.append('\n').append(csvCell(
                    "NOTE: in at least one group the salary and incentive columns do not add up to "
                    + "the payslip gross. Check the payslips behind that group.")).append('\n');
        }
        return sb.toString();
    }

    /** "Division" / "Designation" / "Category", for the first column's heading. */
    private String groupHeader(SalaryAbstractResponse a) {
        String g = a.getGroupBy() == null ? "" : a.getGroupBy().toLowerCase(java.util.Locale.ENGLISH);
        return g.isEmpty() ? "Name" : Character.toUpperCase(g.charAt(0)) + g.substring(1);
    }

    private String abstractCsvRow(SalaryAbstractResponse.Row r, String sno) {
        List<String> c = new java.util.ArrayList<>();
        c.add(csvCell(sno));
        c.add(csvCell(r.getGroupName()));
        c.add(String.valueOf(r.getEmployeeCount()));
        c.add(num(r.getBasic()));
        c.add(num(r.getDa()));
        c.add(num(r.getHra()));
        c.add(num(r.getWa()));
        c.add(num(r.getSi()));
        c.add(num(r.getGrossSalary()));
        c.add(num(r.getAttendanceIncentive()));
        c.add(num(r.getPfEmployee()));
        c.add(num(r.getEsiEmployee()));
        c.add(num(r.getMess()));
        c.add(num(r.getBus()));
        c.add(num(r.getAdvance()));
        c.add(num(r.getOtherIncentive()));
        c.add(num(r.getOtherDedn()));
        c.add(num(r.getNetPaid()));
        c.add(num(r.getEsiEmployer()));
        c.add(num(r.getPfEmployer()));
        c.add(num(r.getCostToCompany()));
        return String.join(",", c);
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  Salary report (per employee)
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    public byte[] salaryReportPdf(SalaryReportResponse data) {
        Context ctx = new Context();
        ctx.setVariable("r", data);
        return reportRenderer.renderToPdf(templateEngine.process(SALARY_REPORT_TEMPLATE, ctx), List.of());
    }

    /** Same columns as the PDF, plus a Status column so draft (sample) rows are never mistaken for payslips. */
    public String salaryReportCsv(SalaryReportResponse r) {
        StringBuilder sb = new StringBuilder();
        sb.append(csvCell(r.getCompanyName())).append('\n');
        sb.append(csvCell("Salary Report for the month of " + r.getPayMonthLabel())).append('\n');
        if (r.isHasDraft()) {
            sb.append(csvCell("SAMPLE - includes figures from payroll runs that are not published yet"))
              .append('\n');
        }
        sb.append('\n');

        sb.append(String.join(",", List.of("E.No", "Employee Name", "Category", "Wages", "Wage Basis", "Days",
                "Holiday Worked", "LOP", "Holiday", "Basic", "DA", "HRA", "Special Inc", "WA", "Gross Pay",
                "Other Inc", "Dedn", "PF", "ESI", "Net Pay", "Status")
                .stream().map(this::csvCell).toList())).append('\n');

        for (SalaryReportResponse.Row row : r.getRows()) {
            sb.append(salaryReportCsvRow(row,
                    row.isDraft() ? "DRAFT" : "PUBLISHED")).append('\n');
        }
        sb.append(salaryReportCsvRow(r.getTotal(), "")).append('\n');
        return sb.toString();
    }

    private String salaryReportCsvRow(SalaryReportResponse.Row w, String status) {
        return String.join(",", List.of(
                csvCell(w.getEmpNo()), csvCell(w.getEmpName()), csvCell(w.getCategory()),
                w.getWages() == null ? "" : num(w.getWages()), csvCell(w.getWageBasis() == null ? "" : w.getWageBasis()),
                num(w.getDays()), num(w.getHolidayWorked()), num(w.getLop()), num(w.getHoliday()),
                num(w.getBasic()), num(w.getDa()), num(w.getHra()), num(w.getSpecialInc()),
                num(w.getWa()), num(w.getGrossPay()), num(w.getOtherInc()), num(w.getDedn()),
                num(w.getPf()), num(w.getEsi()), num(w.getNetPay()), csvCell(status)));
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  Attendance register
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    /** The muster grid: A4 landscape, one row per employee, a short code per day. */
    public byte[] registerPdf(AttendanceRegisterResponse data) {
        return registerPdf(data, RegisterLayout.GRID);
    }

    /**
     * The register in one of two printable shapes, because the two are read for different reasons.
     *
     * <p>{@link RegisterLayout#GRID} reproduces the mill's paper muster roll — A4 landscape, every
     * employee a row, every day a narrow box. It is the document that gets signed. {@link
     * RegisterLayout#DETAILED} is A4 portrait, one page per employee, the days running down with
     * each day's punch times and hours — which is what someone reviewing or disputing a single
     * employee's month actually needs. Same data, same service call; only the layout differs.</p>
     */
    public byte[] registerPdf(AttendanceRegisterResponse data, RegisterLayout layout) {
        Context ctx = new Context();
        ctx.setVariable("r", data);
        String template = layout == RegisterLayout.DETAILED
                ? REGISTER_DETAILED_TEMPLATE
                : REGISTER_TEMPLATE;
        return reportRenderer.renderToPdf(templateEngine.process(template, ctx), List.of());
    }

    /** Which printable shape of the attendance register to render. */
    public enum RegisterLayout {
        /** A4 landscape muster grid — one row per employee, one column per day. */
        GRID,
        /** A4 portrait detail — one page per employee, days running down with punch times. */
        DETAILED;

        /** Parses the request's {@code layout} parameter, defaulting to the signed muster grid. */
        public static RegisterLayout parse(String raw) {
            if (raw == null || raw.isBlank()) return GRID;
            try {
                return valueOf(raw.trim().toUpperCase(java.util.Locale.ENGLISH));
            } catch (IllegalArgumentException e) {
                throw new com.jeevantech.payroll.exception.ValidationException(
                        "layout must be GRID or DETAILED, got: " + raw);
            }
        }
    }

    /**
     * The register as CSV in LONG form: one row per employee per day.
     *
     * <p>Deliberately not the wide muster grid. Long form pivots cleanly in Excel, needs no special
     * handling for 28- vs 31-day months, and keeps the IN and OUT times in their own columns where
     * they can be filtered and sorted. The wide grid is what the on-screen view is for; forcing it
     * into a file would put three values in every cell.</p>
     */
    public String registerCsv(AttendanceRegisterResponse r) {
        StringBuilder sb = new StringBuilder();

        sb.append(csvCell(r.getCompanyName())).append('\n');
        sb.append(csvCell("Attendance Register - " + r.getPeriodLabel())).append('\n').append('\n');

        sb.append(String.join(",", List.of(
                csvCell("Emp No"), csvCell("Employee Name"), csvCell("Department"),
                csvCell("Designation"), csvCell("Date"), csvCell("Day"), csvCell("Status Code"),
                csvCell("Status"), csvCell("In (first)"), csvCell("Out (last)"),
                csvCell("Work Hours")))).append('\n');

        for (AttendanceRegisterResponse.EmployeeRow e : r.getEmployees()) {
            for (AttendanceRegisterResponse.DayCell c : e.getCells()) {
                sb.append(String.join(",", List.of(
                        csvCell(e.getEmpNo()),
                        csvCell(e.getEmpName()),
                        csvCell(e.getDepartment()),
                        csvCell(e.getDesignation()),
                        csvCell(c.getDate().toString()),
                        csvCell(c.getDate().getDayOfWeek()
                                .getDisplayName(java.time.format.TextStyle.SHORT,
                                        java.util.Locale.ENGLISH)),
                        csvCell(c.getCode()),
                        csvCell(r.getLegend().getOrDefault(c.getCode(), c.getCode())),
                        csvCell(c.getInTime()),
                        csvCell(c.getOutTime()),
                        csvCell(c.getWorkHours())))).append('\n');
            }
        }

        // Per-employee period totals, appended so one file answers both "what happened each day"
        // and "what does the month add up to" without a second export.
        sb.append('\n').append(csvCell("Period Totals")).append('\n');
        sb.append(String.join(",", List.of(
                csvCell("Emp No"), csvCell("Employee Name"), csvCell("Present"), csvCell("Half Day"),
                csvCell("Absent"), csvCell("Week Off"), csvCell("Holiday"), csvCell("Holiday Worked"),
                csvCell("Leave"), csvCell("On Duty"), csvCell("Anomaly"), csvCell("No Record"),
                csvCell("Work Hours"),
                csvCell("Attended Days")))).append('\n');
        for (AttendanceRegisterResponse.EmployeeRow e : r.getEmployees()) {
            sb.append(String.join(",", List.of(
                    csvCell(e.getEmpNo()), csvCell(e.getEmpName()),
                    num(e.getPresentDays()), num(e.getHalfDays()), num(e.getAbsentDays()),
                    num(e.getWeekOffDays()), num(e.getHolidayDays()), num(e.getHolidayWorkedDays()),
                    num(e.getLeaveDays()), num(e.getOnDutyDays()), num(e.getAnomalyDays()),
                    num(e.getNoRecordDays()),
                    num(e.getTotalWorkHours()), num(e.getAttendedDays())))).append('\n');
        }

        sb.append('\n').append(csvCell("Legend")).append('\n');
        r.getLegend().forEach((k, v) ->
                sb.append(csvCell(k)).append(',').append(csvCell(v)).append('\n'));

        return sb.toString();
    }

    // ── CSV plumbing ──────────────────────────────────────────────────────────────────────────────

    /**
     * Quote a value so Excel treats it as text.
     *
     * <p>Every non-numeric cell is quoted, not just the ones containing commas. That is what stops
     * Excel from "helpfully" converting an employee number like {@code 007} to {@code 7} or a punch
     * time like {@code 08:24} into a time-of-day serial — both of which corrupt the report while
     * looking perfectly fine on screen.</p>
     */
    private String csvCell(String v) {
        String s = v == null ? "" : v;
        return '"' + s.replace("\"", "\"\"") + '"';
    }

    /** Numbers are emitted bare so they stay numeric and can be summed in the spreadsheet. */
    private String num(BigDecimal v) {
        return v == null ? "0" : v.stripTrailingZeros().toPlainString();
    }
}
