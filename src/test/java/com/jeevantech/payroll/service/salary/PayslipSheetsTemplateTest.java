package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.service.salary.PayslipReportService.PayslipSheet;
import com.jeevantech.payroll.service.salary.PayslipReportService.SheetHalf;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Renders the real two-per-sheet template, with the real Thymeleaf engine, and checks its structure.
 * The HTML is also written to {@code target/payslip-sheets-preview.html} so the layout can be opened
 * in a browser and printed to PDF.
 */
@DisplayName("Bulk payslip sheets template")
class PayslipSheetsTemplateTest {

    private static SpringTemplateEngine engine() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        return engine;
    }

    private static PayslipReportData slip(String empNo, int earningLines, int deductionLines, boolean draft) {
        List<PayslipReportData.Line> earnings = new ArrayList<>();
        for (int i = 1; i <= earningLines; i++) {
            earnings.add(PayslipReportData.Line.builder().particulars("Earning " + i).scale("455.00").amount("11830.0").build());
        }
        List<PayslipReportData.Line> deductions = new ArrayList<>();
        for (int i = 1; i <= deductionLines; i++) {
            deductions.add(PayslipReportData.Line.builder().particulars(i == 1 ? "ESI" : i == 2 ? "PF" : "Loan " + i).scale("").amount("1420.0").build());
        }
        return PayslipReportData.builder()
                .companyName("ASHOK TEXTILE MILLS (P) LTD").employeeCode(empNo).payMonthLabel("November-2026")
                .employeeName("KARTHIKEYAN PERUMAL").employeeNo(empNo).fatherOrHusbandName("PERUMAL")
                .designation("Fitter Linkconer").dateOfJoining("01-05-2026").dateOfBirth("12-07-1997")
                .pan("ABCDE1234F").aadharNo("358176474109").uanNo("101669496083").pfNo("19973").esiNo("6382057953")
                .bankAccountNo("7756599988").presentDays("26").holidayWorkedDays("0").nationalHolidayDays("0")
                .elAvailed("Nil").elBalance("Nil").earnings(earnings).deductions(deductions).totalScale("700.00")
                .totalEarnings("18900").totalDeductions("2082").netPayInWords("Rupees Sixteen Thousand Eight Hundred Eighteen Only")
                .netPay("16818").draftAttendance(draft).build();
    }

    private static SheetHalf half(String empNo, int earningLines, int deductionLines, boolean draft) {
        return new SheetHalf(slip(empNo, earningLines, deductionLines, draft),
                PayslipReportService.zoomFor(Math.max(earningLines, deductionLines)));
    }

    @Test
    @DisplayName("each sheet carries two slips and a cut line; an odd last sheet has one slip and still a cut line")
    void rendersTwoPerSheetWithCutLine() throws Exception {
        List<PayslipSheet> sheets = List.of(
                new PayslipSheet("Division: Spinning  ·  Sheet 1 of 3", half("10001", 4, 3, false), half("10002", 4, 3, false)),
                new PayslipSheet("Division: Spinning  ·  Sheet 2 of 3", half("10003", 12, 12, false), half("10004", 9, 9, true)),
                new PayslipSheet("Division: Spinning  ·  Sheet 3 of 3", half("10005", 4, 3, false), null));
        Context ctx = new Context();
        ctx.setVariable("sheets", sheets);

        String html = engine().process("reports/payslip-sheets", ctx);

        assertEquals(3, count(html, "class=\"sheet\""), "one sheet per plan entry");
        assertEquals(3, count(html, "class=\"cut\""), "a cut line on every sheet, even the last half-empty one");
        assertEquals(3, count(html, "<circle", 2), "one scissors icon on every sheet");
        assertEquals(5, count(html, "Wage Slip (with Form 25-B)"), "five slips in all");
        assertEquals(1, count(html, "PROVISIONAL"), "the draft banner shows on the slip that needs it");
        assertTrue(html.contains("Division: Spinning  ·  Sheet 2 of 3"));
        assertTrue(html.contains("zoom:0.94") && html.contains("zoom:0.66") && html.contains("zoom:0.76"),
                "a long slip is shrunk further than a normal one");
        assertFalse(Pattern.compile("\sth:[a-z]+=").matcher(html).find(), "no template attribute was left unprocessed");

        Path out = Path.of("target", "payslip-sheets-preview.html");
        Files.createDirectories(out.getParent());
        Files.writeString(out, html, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("the single-slip template still renders through the shared fragment")
    void singleSlipStillRenders() {
        Context ctx = new Context();
        ctx.setVariable("p", slip("10001", 4, 3, false));

        String html = engine().process("reports/payslip", ctx);

        assertEquals(1, count(html, "Wage Slip (with Form 25-B)"));
        assertTrue(html.contains("size: A4; margin: 12mm"), "the single slip keeps its own page margin");
        assertTrue(html.contains("KARTHIKEYAN PERUMAL"));
        assertFalse(Pattern.compile("\sth:[a-z]+=").matcher(html).find());
    }

    private static int count(String text, String needle) {
        Matcher m = Pattern.compile(Pattern.quote(needle)).matcher(text);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    private static int count(String text, String needle, int perOccurrence) {
        return count(text, needle) / perOccurrence;
    }
}
