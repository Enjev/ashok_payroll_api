package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.response.tams.AttendanceRegisterResponse;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * <h1>The detailed register — the older, one-page-per-employee layout</h1>
 *
 * <p>Two register layouts now ship side by side behind the Download Report chooser: the muster
 * GRID (a day per column, landscape, everyone on one continuous sheet) and this DETAILED one (a
 * day per ROW, portrait, one page each). They are deliberate opposites, and the thing that makes
 * them opposites — {@code page-break-after} — is one CSS line in each file, so a copy-paste
 * between the two templates silently turns one into the other.</p>
 *
 * <p>This template was restored from git history rather than written fresh, which adds two risks a
 * compile cannot catch:</p>
 *
 * <ol>
 *   <li><b>Model drift.</b> It reads {@code AttendanceRegisterResponse} as that DTO looked when it
 *       was last live. A field renamed since would render as a Thymeleaf property error at
 *       download time, not at build time.</li>
 *   <li><b>{@code #temporals}.</b> Unlike the grid, this template formats dates with
 *       {@code #temporals.format}. That expression object lives in Thymeleaf core only from 3.1
 *       (before that it needed the java8time extras module). If the dialect behind it ever goes
 *       missing the register throws on render — again only at download time.</li>
 * </ol>
 *
 * <p>No database and no Spring context: the repositories are mocked so this runs on a bare
 * {@code mvn test}, matching {@link AttendanceRegisterGridTest}.</p>
 */
@DisplayName("Attendance register — detailed layout: portrait, a page per employee")
class AttendanceRegisterDetailedTest {

    private static final String DEPT = "HUMAN RESOURCES";

    private EmpAttendDailySummaryRepository dailyRepository;
    private EmpMasterRepository empMasterRepository;
    private AttendanceRegisterService service;

    @BeforeEach
    void setUp() {
        dailyRepository = mock(EmpAttendDailySummaryRepository.class);
        empMasterRepository = mock(EmpMasterRepository.class);
        MasterCompanyRepository companyRepository = mock(MasterCompanyRepository.class);

        MasterCompany company = mock(MasterCompany.class);
        when(company.getCompanyName()).thenReturn("Ashok Textile Mills (P) Ltd");
        when(companyRepository.findAll()).thenReturn(List.of(company));

        service = new AttendanceRegisterService(
                dailyRepository, empMasterRepository, companyRepository);
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  The page: portrait, and one employee per sheet
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("the page is portrait A4 — the grid's landscape must not leak in here")
    void pageIsPortraitA4() {
        String html = renderTwoEmployees();

        assertTrue(html.contains("size: A4"), "the detailed register must declare A4");
        // The user's requirement was that BOTH outputs print on A4; only the grid is landscape.
        // Gotenberg is sent preferCssPageSize=true, so this @page rule is what decides.
        assertFalse(html.contains("size: A4 landscape"),
                "the detailed register is portrait — a day per row fits 210mm, and landscape here "
                        + "would waste half the sheet");
    }

    @Test
    @DisplayName("each employee starts a new page — the opposite of the grid, on purpose")
    void oneEmployeePerPage() {
        String html = renderTwoEmployees();

        assertTrue(html.contains("page-break-after: always"),
                "the detailed layout gives each employee their own sheet; without this the pages "
                        + "run together and a two-employee report cannot be handed out separately");
        // ...but not on the last one, or the PDF ends with a blank trailing page.
        assertTrue(html.contains(".emp:last-child") || html.contains("page-break-after: auto"),
                "the final employee must not force a trailing blank page");
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  The model and #temporals — the two things restoring from git history can break
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("every employee in the response reaches the paper")
    void everyEmployeeIsPrinted() {
        String html = renderTwoEmployees();

        assertEquals(2, count(html, "<h1"), "one titled section per employee");
        assertTrue(html.contains("11511") && html.contains("11512"),
                "both employee numbers must appear");
        assertTrue(html.contains("PANDIAN") && html.contains("KUMAR"),
                "both employee names must appear");
    }

    @Test
    @DisplayName("#temporals formats the date column — resolves without the java8time extras")
    void datesAreFormattedByTemporals() {
        String html = renderTwoEmployees();

        // The literal proof that #temporals resolved: an unresolved expression object throws, and
        // a silently empty one would leave the date cell blank rather than printing this.
        assertTrue(html.contains("01-09-2026"),
                "the date column must print dd-MM-yyyy via #temporals");
        assertTrue(html.contains("Tue"),
                "the day column must print the short weekday via #temporals — 2026-09-01 is a "
                        + "Tuesday");
    }

    @Test
    @DisplayName("an employee with no records still gets a page, and says why")
    void missingEmployeeStillGetsAPage() {
        LocalDate from = LocalDate.of(2026, 9, 1);
        LocalDate to = LocalDate.of(2026, 9, 30);
        when(empMasterRepository.findIdentityRowsByEmpNos(anyList()))
                .thenReturn(List.<Object[]>of(
                        new Object[]{"11511", "PANDIAN", null, "B", DEPT, "Officer"}));
        // No cells at all for this employee.
        when(dailyRepository.findRegisterCellsForEmployees(anyList(), any(), any()))
                .thenReturn(List.<Object[]>of());

        String html = render(service.build(from, to, List.of("11511")));

        assertTrue(html.contains("11511"), "the employee must still be printed");
        assertTrue(html.contains("never processed by the attendance engine"),
                "a no-record employee must be distinguishable from an absent one on paper");
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  GOTENBERG FETCHES NOTHING
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("nothing is fetched — Gotenberg renders this file alone in an empty directory")
    void fetchesNothing() {
        String html = renderTwoEmployees();

        // Gotenberg receives this one file and nothing else, so any external reference resolves to
        // nothing and is dropped without an error: a PDF that looks right in a browser and broken
        // on paper.
        assertFalse(html.contains("<link "), "no external stylesheet may be referenced");
        assertFalse(html.contains("<img"), "no image may be referenced");
        assertFalse(html.contains("@import"), "no CSS import may be referenced");
        assertFalse(html.contains("@font-face"), "no webfont may be referenced");
        assertFalse(html.toLowerCase().contains("url("), "nothing may be fetched by URL");
        assertFalse(html.contains("<script"), "no script may be referenced or inlined");
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  Fixtures
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    /** Two employees over one September day — enough to prove the per-employee page break. */
    private String renderTwoEmployees() {
        LocalDate from = LocalDate.of(2026, 9, 1);
        LocalDate to = LocalDate.of(2026, 9, 30);
        when(empMasterRepository.findIdentityRowsByEmpNos(anyList()))
                .thenReturn(List.<Object[]>of(
                        new Object[]{"11511", "PANDIAN", null, "B", DEPT, "Officer"},
                        new Object[]{"11512", "KUMAR", null, "S", "SPINNING", "Operator"}));
        when(dailyRepository.findRegisterCellsForEmployees(anyList(), any(), any()))
                .thenReturn(List.<Object[]>of(
                        cell("11511", from, "PRESENT"),
                        cell("11512", from, "WEEK_OFF")));

        AttendanceRegisterResponse r = service.build(from, to, List.of("11511", "11512"));
        assertEquals(2, r.getEmployees().size(), "fixture must produce two employees");
        return render(r);
    }

    /**
     * returns: empNo, attendDate, status, firstInTime, lastOutTime, totalWorkHours, overtimeMins,
     * permissionMins, onDutyMins.
     */
    private static Object[] cell(String empNo, LocalDate date, String status) {
        return new Object[]{
                empNo, date, status,
                LocalTime.of(8, 24), LocalTime.of(17, 33), new BigDecimal("8.5"),
                0, 0, 0};
    }

    /**
     * Renders the real production template with a {@link SpringTemplateEngine}, as
     * {@code SalaryReportRenderService} does — SpEL rather than OGNL, and the standard dialect,
     * which is what puts {@code #temporals} within reach.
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
        return engine.process("reports/attendance-register-detailed", ctx);
    }

    private static int count(String haystack, String needle) {
        int n = 0;
        for (int i = haystack.indexOf(needle); i >= 0; i = haystack.indexOf(needle, i + 1)) n++;
        return n;
    }
}
