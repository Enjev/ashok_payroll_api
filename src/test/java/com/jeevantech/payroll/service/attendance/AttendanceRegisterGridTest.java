package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.response.tams.AttendanceRegisterResponse;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Nested;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * <h1>The printed register's grid: day columns, printed codes and Sum(X)</h1>
 *
 * <p>The PDF is the mill's paper muster roll — one row per employee, one COLUMN per calendar day,
 * a short code in each box. Three things about that shape can silently go wrong, and all three are
 * invisible until somebody prints a month and counts on paper:</p>
 *
 * <ol>
 *   <li><b>The day count.</b> A 28-day February must produce 28 columns and a 31-day January 31.
 *       Nothing here may hardcode 30, and nothing may do month arithmetic of its own.</li>
 *   <li><b>The printed codes.</b> The paper says {@code X} for present and leaves an unrecorded day
 *       BLANK. The application says {@code P} and {@code -}. Getting that translation wrong prints
 *       a register whose legend does not match its own cells.</li>
 *   <li><b>Sum(X).</b> Two decimals, and a half day worth 0.5 — which is the only reason the column
 *       has decimals at all.</li>
 * </ol>
 *
 * <p><b>No database, no Spring context.</b> The three repositories are mocked, so this runs on a
 * bare {@code mvn test}. That is deliberate: the existing {@code AttendanceRegisterServiceTest} is
 * a {@code @SpringBootTest} gated on a staging database and therefore skipped on most machines,
 * which leaves the grid arithmetic — the part a renderer depends on positionally — unguarded
 * exactly where it is easiest to break.</p>
 */
@DisplayName("Attendance register — printed grid: day columns, codes and Sum(X)")
class AttendanceRegisterGridTest {

    private static final String EMP = "11511";
    private static final String DEPT = "HUMAN RESOURCES";

    private EmpAttendDailySummaryRepository dailyRepository;
    private EmpMasterRepository empMasterRepository;
    private MasterCompanyRepository companyRepository;
    private AttendanceRegisterService service;

    @BeforeEach
    void setUp() {
        dailyRepository = mock(EmpAttendDailySummaryRepository.class);
        empMasterRepository = mock(EmpMasterRepository.class);
        companyRepository = mock(MasterCompanyRepository.class);

        MasterCompany company = mock(MasterCompany.class);
        when(company.getCompanyName()).thenReturn("Ashok Textile Mills (P) Ltd");
        when(companyRepository.findAll()).thenReturn(List.of(company));

        // empNo, firstName, middleName, lastName, department, designation
        when(empMasterRepository.findIdentityRowsByEmpNos(anyList()))
                .thenReturn(List.<Object[]>of(
                        new Object[]{EMP, "PANDIAN", null, "B", DEPT, "Officer"}));

        service = new AttendanceRegisterService(
                dailyRepository, empMasterRepository, companyRepository);
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  1. The day axis — the 28 / 31 column requirement
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("a 28-day February produces exactly 28 day columns, end to end")
    void februaryHas28DayColumns() {
        assertDayColumns(YearMonth.of(2026, 2), 28);
    }

    @Test
    @DisplayName("a 31-day January produces exactly 31 day columns, end to end")
    void januaryHas31DayColumns() {
        assertDayColumns(YearMonth.of(2026, 1), 31);
    }

    @Test
    @DisplayName("a 29-day leap February produces 29 — the case month arithmetic gets wrong")
    void leapFebruaryHas29DayColumns() {
        assertDayColumns(YearMonth.of(2028, 2), 29);
    }

    /**
     * Asserts the column count all the way through: the DTO's day axis, every employee's cell list,
     * and the rendered HTML's own {@code <col>} and {@code <th>} elements.
     *
     * <p>The rendered count is the one that matters and the one a DTO-only test misses. A template
     * that iterated a hardcoded 1..30 would satisfy every assertion about {@code r.getDays()} and
     * still print February with two phantom columns.</p>
     */
    private void assertDayColumns(YearMonth month, int expectedDays) {
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        stubCells(List.<Object[]>of(cell(EMP, from, "PRESENT")), from, to);

        AttendanceRegisterResponse r = service.build(from, to, List.of(EMP));

        assertEquals(expectedDays, r.getDays().size(), "day axis");
        assertEquals(expectedDays, r.getDayLabels().size(), "dayLabels must align with days");
        assertEquals(expectedDays, r.getEmployees().get(0).getCells().size(),
                "the row must be rectangular: one cell per day");

        String html = render(r);
        assertEquals(expectedDays, count(html, "class=\"c-day\""),
                "the template must declare one <col> per day, got a different number for "
                + month + " — check nothing iterates a fixed 1..30");
        assertEquals(expectedDays + 4, countTh(html),
                "the header must be E.No + Name + " + expectedDays + " days + Sum(X) + Dept");

        // The first and last day numbers must actually be printed, so an off-by-one that drops a
        // column from one end (and pads the other) cannot pass on count alone.
        assertTrue(html.contains(">1</th>"), "day 1 must be a column header");
        assertTrue(html.contains(">" + expectedDays + "</th>"),
                "day " + expectedDays + " must be a column header");
        assertFalse(html.contains(">" + (expectedDays + 1) + "</th>"),
                "there must be no day " + (expectedDays + 1) + " column in " + month);
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  2. Sum(X)
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Sum(X)")
    class SumOfX {

        @Test
        @DisplayName("counts present days, two decimals, as the paper prints them")
        void wholeDaysPrintWithTwoDecimals() {
            // 14 present days, nothing else — the reference row on the paper register.
            LocalDate from = LocalDate.of(2026, 9, 1);
            LocalDate to = LocalDate.of(2026, 9, 30);
            List<Object[]> rows = new ArrayList<>();
            for (int d = 1; d <= 14; d++) {
                rows.add(cell(EMP, LocalDate.of(2026, 9, d), "PRESENT"));
            }
            stubCells(rows, from, to);

            AttendanceRegisterResponse.EmployeeRow e =
                    service.build(from, to, List.of(EMP)).getEmployees().get(0);

            assertEquals("14.00", e.getSumPresentDays().toString(),
                    "the paper prints 14.00, not 14 — a bare integer reads as a different figure "
                    + "in a column of two-decimal values");
        }

        @Test
        @DisplayName("a half day contributes 0.5, which is why the column has decimals at all")
        void halfDayContributesAHalf() {
            LocalDate from = LocalDate.of(2026, 9, 1);
            LocalDate to = LocalDate.of(2026, 9, 30);
            List<Object[]> rows = new ArrayList<>();
            for (int d = 1; d <= 14; d++) {
                rows.add(cell(EMP, LocalDate.of(2026, 9, d), "PRESENT"));
            }
            rows.add(cell(EMP, LocalDate.of(2026, 9, 15), "HALF_DAY"));
            stubCells(rows, from, to);

            AttendanceRegisterResponse.EmployeeRow e =
                    service.build(from, to, List.of(EMP)).getEmployees().get(0);

            assertEquals("14.50", e.getSumPresentDays().toString(),
                    "14 present + 1 half day = 14.50");
        }

        @Test
        @DisplayName("every half-day variant counts 0.5, not zero and not one")
        void allHalfDayVariantsCountAHalf() {
            // These four statuses all print as HD*, and they used to fall through the totals switch
            // into no bucket at all. Counting them as a whole day would overstate attendance;
            // counting them as nothing would understate it. Both are wrong on a pay-adjacent report.
            LocalDate from = LocalDate.of(2026, 9, 1);
            LocalDate to = LocalDate.of(2026, 9, 30);
            stubCells(List.of(
                    cell(EMP, LocalDate.of(2026, 9, 1), "HALF_DAY"),
                    cell(EMP, LocalDate.of(2026, 9, 2), "HALF_DAY_LEAVE"),
                    cell(EMP, LocalDate.of(2026, 9, 3), "HALF_DAY_ON_DUTY"),
                    cell(EMP, LocalDate.of(2026, 9, 4), "HALF_DAY_PERMISSION")), from, to);

            AttendanceRegisterResponse.EmployeeRow e =
                    service.build(from, to, List.of(EMP)).getEmployees().get(0);

            assertEquals("2.00", e.getSumPresentDays().toString(),
                    "four half days are two days");
        }

        @Test
        @DisplayName("non-working and non-X days add nothing, however many there are")
        void nonPresentDaysAddNothing() {
            LocalDate from = LocalDate.of(2026, 9, 1);
            LocalDate to = LocalDate.of(2026, 9, 30);
            stubCells(List.of(
                    cell(EMP, LocalDate.of(2026, 9, 1), "WEEK_OFF"),
                    cell(EMP, LocalDate.of(2026, 9, 2), "ABSENT"),
                    cell(EMP, LocalDate.of(2026, 9, 3), "HOLIDAY"),
                    cell(EMP, LocalDate.of(2026, 9, 4), "LEAVE"),
                    cell(EMP, LocalDate.of(2026, 9, 5), "ANOMALY")), from, to);

            AttendanceRegisterResponse.EmployeeRow e =
                    service.build(from, to, List.of(EMP)).getEmployees().get(0);

            assertEquals("0.00", e.getSumPresentDays().toString(),
                    "no X in the row means 0.00, and the column must say so rather than be blank");
        }

        @Test
        @DisplayName("Sum(X) equals the number of X's actually printed in the row")
        void sumAgreesWithWhatIsPrinted() {
            // The column is headed "Sum(X)" and the way anybody checks it is by counting the X's
            // along the row. If it were derived from an internal bucket instead of from the printed
            // cells, the two could drift and the reader would be right and the report wrong.
            LocalDate from = LocalDate.of(2026, 9, 1);
            LocalDate to = LocalDate.of(2026, 9, 30);
            List<Object[]> rows = new ArrayList<>();
            for (int d = 1; d <= 20; d++) {
                rows.add(cell(EMP, LocalDate.of(2026, 9, d),
                        d % 7 == 0 ? "WEEK_OFF" : "PRESENT"));
            }
            stubCells(rows, from, to);

            AttendanceRegisterResponse.EmployeeRow e =
                    service.build(from, to, List.of(EMP)).getEmployees().get(0);

            long printedX = e.getCells().stream()
                    .filter(c -> "X".equals(c.getPrintCode())).count();
            assertEquals(0, new BigDecimal(printedX).compareTo(e.getSumPresentDays()),
                    "Sum(X) must equal the count of printed X cells");
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  3. Printed codes
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("present prints X, week off prints WO, an unrecorded day prints blank")
    void printedCodesMatchThePaper() {
        LocalDate from = LocalDate.of(2026, 9, 1);
        LocalDate to = LocalDate.of(2026, 9, 30);
        stubCells(List.of(
                cell(EMP, LocalDate.of(2026, 9, 1), "PRESENT"),
                cell(EMP, LocalDate.of(2026, 9, 6), "WEEK_OFF")), from, to);

        AttendanceRegisterResponse.EmployeeRow e =
                service.build(from, to, List.of(EMP)).getEmployees().get(0);

        assertEquals("X", e.getCells().get(0).getPrintCode(), "a present day is a tick-like X");
        assertEquals("WO", e.getCells().get(5).getPrintCode(), "a week off stays WO");
        // Day 2 has no row at all. On the paper that box is simply empty.
        assertEquals("", e.getCells().get(1).getPrintCode(),
                "a day with no record prints BLANK, not '-' and certainly not 'A'");
        assertTrue(e.getCells().get(1).isNoRecord());

        // The app's own vocabulary must be untouched: the JSON API, the CSV and the on-screen
        // legend all speak P and '-', and a client receiving X or "" instead would break.
        assertEquals("P", e.getCells().get(0).getCode(), "the app code must remain P");
        assertEquals("-", e.getCells().get(1).getCode(), "the app code must remain '-'");
    }

    @Test
    @DisplayName("no printed code exceeds three characters, whatever the engine sends")
    void printedCodesFitTheColumn() {
        // A fourth character wraps a ~6mm day cell, which makes that one row taller than every
        // other row on the page and breaks the grid. An unknown status must still be visible, so it
        // is clipped rather than dropped.
        LocalDate from = LocalDate.of(2026, 9, 1);
        LocalDate to = LocalDate.of(2026, 9, 30);
        stubCells(List.of(
                cell(EMP, LocalDate.of(2026, 9, 1), "SOME_BRAND_NEW_ENGINE_STATUS"),
                cell(EMP, LocalDate.of(2026, 9, 2), "HALF_DAY_PERMISSION"),
                cell(EMP, LocalDate.of(2026, 9, 3), "HOLIDAY_WORKED")), from, to);

        AttendanceRegisterResponse.EmployeeRow e =
                service.build(from, to, List.of(EMP)).getEmployees().get(0);

        for (AttendanceRegisterResponse.DayCell c : e.getCells()) {
            assertTrue(c.getPrintCode().length() <= 3,
                    "printed code '" + c.getPrintCode() + "' is too wide for a day column");
        }
        assertFalse(e.getCells().get(0).getPrintCode().isEmpty(),
                "an unrecognised status must still print something, so it looks odd rather than "
                + "vanishing into a blank box that means 'no record'");
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  4. The rendered page
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("the page is landscape, repeats its header, and fetches nothing")
    void pageSetupIsRight() {
        LocalDate from = LocalDate.of(2026, 9, 1);
        LocalDate to = LocalDate.of(2026, 9, 30);
        stubCells(List.<Object[]>of(cell(EMP, from, "PRESENT")), from, to);
        String html = render(service.build(from, to, List.of(EMP)));

        // Gotenberg is sent preferCssPageSize=true, so this @page rule is what sets orientation.
        // 31 day columns plus four identity columns do not fit 210mm of portrait A4.
        assertTrue(html.contains("size: A4 landscape"),
                "the register must declare landscape in @page — the renderer defers to it");
        // Without this, page two of a multi-page register is a column of bare X's with no day
        // numbers above them.
        assertTrue(html.contains("display: table-header-group"),
                "the table header must repeat on every printed page");

        // GOTENBERG FETCHES NOTHING: it renders this file from a directory containing only this
        // file, so any external reference resolves to nothing and is silently dropped — a PDF that
        // looks right in a browser and broken on paper.
        assertFalse(html.contains("<link "), "no external stylesheet may be referenced");
        assertFalse(html.contains("<img"), "no image may be referenced");
        assertFalse(html.contains("@import"), "no CSS import may be referenced");
        assertFalse(html.contains("@font-face"), "no webfont may be referenced");
        assertFalse(html.toLowerCase().contains("url("), "nothing may be fetched by URL");
        assertFalse(html.contains("<script"), "no script may be referenced or inlined");
    }

    @Test
    @DisplayName("employees flow down one continuous document, not one page each")
    void employeesAreContinuous() {
        LocalDate from = LocalDate.of(2026, 9, 1);
        LocalDate to = LocalDate.of(2026, 9, 30);

        when(empMasterRepository.findIdentityRowsByEmpNos(anyList()))
                .thenReturn(List.<Object[]>of(
                        new Object[]{"11511", "PANDIAN", null, "B", DEPT, "Officer"},
                        new Object[]{"11512", "KUMAR", null, "S", "SPINNING", "Operator"},
                        new Object[]{"11513", "RAJA", null, "M", "WEAVING", "Operator"}));
        stubCells(List.of(
                cell("11511", from, "PRESENT"),
                cell("11512", from, "PRESENT"),
                cell("11513", from, "WEEK_OFF")), from, to);

        AttendanceRegisterResponse r =
                service.build(from, to, List.of("11511", "11512", "11513"));
        assertEquals(3, r.getEmployees().size());

        String html = render(r);
        // One table, one header, three body rows — the earlier layout emitted a page per employee.
        assertEquals(1, count(html, "<thead"), "there must be a single table, not one per employee");
        assertEquals(3, count(html, "<td class=\"eno\""), "one row per employee");
        assertFalse(html.contains("page-break-after: always"),
                "employees must run continuously; nothing may force a page per employee");
    }

    @Test
    @DisplayName("the employee number prints raw — no thousands separator")
    void employeeNumberIsNotFormattedAsANumber() {
        // The paper reference shows "11,511". That was the old spreadsheet formatting a text
        // identifier as a number; an employee number with a comma in it does not exist.
        LocalDate from = LocalDate.of(2026, 9, 1);
        LocalDate to = LocalDate.of(2026, 9, 30);
        stubCells(List.<Object[]>of(cell(EMP, from, "PRESENT")), from, to);
        String html = render(service.build(from, to, List.of(EMP)));

        assertTrue(html.contains(">11511<"), "the employee number must print exactly as stored");
        assertFalse(html.contains(">11,511<"), "no thousands separator in an employee number");
    }

    @Test
    @DisplayName("the heading and the Sum(X)/Dept columns read as the paper register does")
    void headingAndTrailingColumns() {
        LocalDate from = LocalDate.of(2026, 9, 1);
        LocalDate to = LocalDate.of(2026, 9, 30);
        stubCells(List.<Object[]>of(cell(EMP, from, "PRESENT")), from, to);
        AttendanceRegisterResponse r = service.build(from, to, List.of(EMP));

        assertEquals("September-2026", r.getPaperPeriodLabel(),
                "the paper heading reads 'September-2026' — hyphenated, as the old register does");
        // The app's own label is unchanged, because the screen and the CSV already use it.
        assertEquals("September 2026", r.getPeriodLabel());

        String html = render(r);
        assertTrue(html.contains("Attendance Register for the month of"), "heading wording");
        assertTrue(html.contains("September-2026"), "heading period");
        assertTrue(html.contains("Ashok Textile Mills (P) Ltd"), "company name");
        assertTrue(html.contains("Sum(X)"), "the total column must be headed Sum(X)");
        // The department is clipped by the column width in CSS, never shortened in code: the
        // paper's truncated "HUMAN" is the column doing that to "HUMAN RESOURCES".
        assertTrue(html.contains(DEPT), "the full department name must reach the page");
        assertTrue(html.contains("text-overflow: ellipsis"),
                "truncation must be the column's job, not the server's");
    }

    @Test
    @DisplayName("a partial range is headed as a range, not as a month")
    void partialRangeIsNotLabelledAsAMonth() {
        LocalDate from = LocalDate.of(2026, 9, 1);
        LocalDate to = LocalDate.of(2026, 9, 15);
        stubCells(List.<Object[]>of(cell(EMP, from, "PRESENT")), from, to);
        AttendanceRegisterResponse r = service.build(from, to, List.of(EMP));

        assertEquals(15, r.getDays().size());
        assertEquals("01-09-2026 to 15-09-2026", r.getPaperPeriodLabel(),
                "half a month must not be headed 'September-2026'");
        assertEquals(15, count(render(r), "class=\"c-day\""),
                "the grid must follow the requested range, not the calendar month");
    }

    @Test
    @DisplayName("an employee with no attendance still gets a row, blank throughout")
    void missingEmployeeStillGetsARow() {
        LocalDate from = LocalDate.of(2026, 9, 1);
        LocalDate to = LocalDate.of(2026, 9, 30);
        stubCells(List.<Object[]>of(), from, to);

        AttendanceRegisterResponse r = service.build(from, to, List.of(EMP));
        AttendanceRegisterResponse.EmployeeRow e = r.getEmployees().get(0);

        assertEquals(30, e.getCells().size());
        assertTrue(e.getCells().stream().allMatch(c -> c.getPrintCode().isEmpty()),
                "every box is empty — the days were never processed, not judged absent");
        assertEquals("0.00", e.getSumPresentDays().toString());
        assertEquals(0, BigDecimal.ZERO.compareTo(e.getAbsentDays()),
                "an unprocessed day must NOT be counted as absent");
        assertTrue(r.getEmployeesWithNoData().contains(EMP));

        // The row must be on the page, and the reader must be told why it is blank — otherwise a
        // blank row is indistinguishable from an employee who was never included.
        String html = render(r);
        assertTrue(html.contains(">" + EMP + "<"), "the employee must still appear");
        assertTrue(html.contains("No attendance recorded anywhere in this period for"),
                "a blank row must be explained on the page");
    }

    // ── fixtures and plumbing ─────────────────────────────────────────────────────────────────────

    /**
     * One row of the register-cell projection, in the exact column order the repository query
     * returns: empNo, attendDate, status, firstInTime, lastOutTime, totalWorkHours, overtimeMins,
     * permissionMins, onDutyMins.
     */
    private static Object[] cell(String empNo, LocalDate date, String status) {
        return new Object[]{
                empNo, date, status,
                LocalTime.of(8, 24), LocalTime.of(17, 33), new BigDecimal("8.5"),
                0, 0, 0};
    }

    private void stubCells(List<Object[]> rows, LocalDate from, LocalDate to) {
        when(dailyRepository.findRegisterCellsForEmployees(anyList(), any(), any()))
                .thenReturn(rows);
    }

    /**
     * Renders the real production template. Built per call rather than held static so a template
     * edit cannot be masked by Thymeleaf's cache across tests.
     *
     * <p>A {@link SpringTemplateEngine}, matching production (SalaryReportRenderService uses the
     * Spring-configured one) and, more practically, because it evaluates expressions with SpEL. The
     * plain {@code TemplateEngine} evaluates with OGNL, which a Spring Boot app does not put on the
     * classpath at all, so a template rendered with it fails with {@code NoClassDefFoundError}
     * rather than with anything informative.</p>
     *
     * <p>No dialect beyond the standard one is registered, which is also a constraint on the
     * template: it must not need {@code #temporals}, which would make the printed register depend
     * on an extras module configured somewhere else entirely.</p>
     */
    private static String render(AttendanceRegisterResponse r) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        resolver.setCacheable(false);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);

        Context ctx = new Context();
        ctx.setVariable("r", r);
        return engine.process("reports/attendance-register", ctx);
    }

    private static int count(String haystack, String needle) {
        int n = 0;
        for (int i = haystack.indexOf(needle); i >= 0; i = haystack.indexOf(needle, i + 1)) n++;
        return n;
    }

    /** {@code <th>} elements inside the (single) thead, which is the printed column count. */
    private static int countTh(String html) {
        int thead = html.indexOf("<thead");
        assertTrue(thead >= 0, "the grid must have a thead");
        // Start AFTER the opening tag: "<thead" itself matches "<th" and would inflate the count.
        int start = html.indexOf('>', thead) + 1;
        int end = html.indexOf("</thead>");
        assertTrue(end > start, "the grid's thead must not be empty");
        return count(html.substring(start, end), "<th");
    }
}
