package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterCompanyBankAccountRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.salary.PayrollDocumentRepository;
import com.jeevantech.payroll.service.report.PayrollDocumentFileService.Document;
import com.jeevantech.payroll.service.salary.engine.BenefitNormsResolver;
import com.jeevantech.payroll.service.salary.engine.BenefitNormsSnapshot;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PayrollDocumentServiceTest {

    @Mock PayrollDocumentRepository repository;
    @Mock MasterCompanyRepository companyRepository;
    @Mock MasterCompanyBankAccountRepository companyBankRepository;
    @Mock BenefitNormsResolver normsResolver;
    @InjectMocks PayrollDocumentService service;

    private static BigDecimal d(String v) { return new BigDecimal(v); }

    /** One published payslip row, in the repository's column order. */
    private static Object[] slip(String empNo, String name, String net, String days, String gross,
                                 String pfEe, String pfBase, String eps, String epf,
                                 String esiEe, String esiBase) {
        // LOP is stored on the payslip; here it is the shortfall against 26 days, as the old file showed it.
        String lop = d(days).compareTo(d("26")) >= 0 ? "0" : d("26").subtract(d(days)).toPlainString();
        return slip(empNo, name, net, days, gross, pfEe, pfBase, eps, epf, esiEe, esiBase, lop);
    }

    private static Object[] slip(String empNo, String name, String net, String days, String gross,
                                 String pfEe, String pfBase, String eps, String epf,
                                 String esiEe, String esiBase, String lop) {
        return new Object[]{empNo, name, 1L, d(net), d(days), d("0"), d("0"), d("0"),
                d(pfEe), d(pfBase), d(eps), d(epf), d(esiEe), d(esiBase), d(gross), "PUBLISHED", d(lop)};
    }

    private static Object[] account(String empNo, String number, String ifsc, String bank) {
        return new Object[]{empNo, number, ifsc, bank, true, "Operative", "SALARY", 1};
    }

    private static BenefitNormsSnapshot norms(String name, String ceiling, String employer,
                                              String admin, String edli) {
        return new BenefitNormsSnapshot(name, d("0"), d(ceiling), d("0"), d(employer), d("8.33"), d(admin),
                d(edli), d("0"), LocalDate.of(2020, 1, 1), null, null, null, null, null);
    }

    private void stub(List<Object[]> slips) {
        when(repository.publishedRows(anyString(), any(), any())).thenReturn(slips);
        when(repository.uncappedEsiBases(anyString())).thenReturn(List.<Object[]>of(
                new Object[]{"10212", 1L, d("23400")}));
        when(repository.bankAccounts(any())).thenReturn(List.<Object[]>of(
                account("8597", "000100000000001", "TMBL0000000", "TAMILNAD MERCANTILE BANK LTD"),
                account("9909", "0003000001", "IDIB000N001", "INDIAN BANK")));
        when(repository.statutoryNumbers(any())).thenReturn(List.<Object[]>of(
                new Object[]{"8597", "100000000001", "5100000003"},
                new Object[]{"9909", "100000000002", "5100000001"},
                new Object[]{"10212", "", "5100000002"}));
        when(repository.exitsBetween(any(), any())).thenReturn(List.<Object[]>of(
                new Object[]{"9909", LocalDate.of(2026, 10, 10)}));
        when(repository.activeRuns(anyString())).thenReturn(List.of());
        when(companyRepository.findByIsActiveTrue()).thenReturn(List.of(MasterCompany.builder()
                .companyId(1).companyName("ASHOK TEXTILE MILLS (P) LTD").email("accounts@example.com").build()));
        when(companyBankRepository.findByCompanyCompanyIdAndIsActiveTrue(1)).thenReturn(List.of());
        when(normsResolver.pf(any())).thenReturn(Optional.of(norms("PF", "15000", "12", "0.5", "0.5")));
        when(normsResolver.esi(any())).thenReturn(Optional.of(norms("ESI", "21000", "3.25", "0", "0")));
    }

    private static List<Object[]> month() {
        return List.<Object[]>of(
                slip("10212", "TEST MEMBER THREE", "21477", "26", "23400", "1800", "15000", "1250", "550", "176", "23400"),
                slip("9909", "TEST MEMBER TWO", "13040", "9", "4545", "354", "2950", "246", "108", "35", "4545"),
                slip("8597", "TEST MEMBER ONE", "35000", "30", "12600", "981", "8176", "681", "300", "95", "12600"));
    }

    private static PayrollDocumentFileService files() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        return new PayrollDocumentFileService(engine, null);
    }

    @Test
    void splitsBanksAndReportsWhoIsLeftOut() {
        stub(month());
        PayrollDocumentsResponse r = service.build("2026-10", null, null, false, null, null);

        assertEquals("October-2026", r.getPayMonthLabel());
        assertEquals("IDIB", r.getTransferIfscPrefix());
        assertEquals(1, r.getNeft().getRows().size());
        assertEquals("000100000000001", r.getNeft().getRows().get(0).getAccountNumber());
        assertEquals(13040, r.getTransfer().getTotal());
        assertEquals(1, r.getCash().getRows().size());
        assertEquals("10212", r.getCash().getRows().get(0).getEmpNo());
        assertEquals("No bank account", r.getCash().getRows().get(0).getReason());
        assertEquals(21477, r.getCash().getTotal());
        assertTrue(r.getIssues().stream().anyMatch(i -> i.getType().equals("NO_UAN") && i.getEmpNo().equals("10212")));
    }

    @Test
    void paysOnlyIntoAUsablePrimaryAccountAndEveryoneElseInCash() {
        List<Object[]> slips = new ArrayList<>();
        for (String no : List.of("1", "2", "3", "4", "5", "6", "7")) {
            slips.add(slip(no, "TEST " + no, "1000", "26", "1000", "0", "0", "0", "0", "0", "0"));
        }
        stub(slips);
        when(repository.bankAccounts(any())).thenReturn(List.of(
                account("1", "000100000000001", "TMBL0000000", "OTHER BANK"),
                new Object[]{"2", "2222", "IDIB000N001", "INDIAN BANK", false, "Operative", "SALARY", 2},
                new Object[]{"3", "3333", "IDIB000N001", "INDIAN BANK", true, "In-operative", "SALARY", 3},
                new Object[]{"3", "3334", "IDIB000N001", "INDIAN BANK", false, "Operative", "SALARY", 4},
                new Object[]{"4", "4444", " ", "INDIAN BANK", true, "Operative", "SALARY", 5},
                new Object[]{"5", null, "IDIB000N001", "INDIAN BANK", true, "Operative", "SALARY", 6},
                account("7", "7777", "IDIB000N001", "INDIAN BANK")));
        PayrollDocumentsResponse r = service.build("2026-10", null, null, false, null, null);

        assertEquals(List.of("1"), r.getNeft().getRows().stream().map(x -> x.getEmpNo()).toList());
        assertEquals(List.of("7"), r.getTransfer().getRows().stream().map(x -> x.getEmpNo()).toList());
        assertEquals(List.of(
                        "2: No account is marked primary",
                        "3: Primary account is in-operative",
                        "4: No IFSC code on the primary account",
                        "5: No account number on the primary account",
                        "6: No bank account"),
                r.getCash().getRows().stream().map(x -> x.getEmpNo() + ": " + x.getReason()).toList());
        // Every rupee of net pay is in exactly one of the three payment lists.
        assertEquals(7000, r.getNeft().getTotal() + r.getTransfer().getTotal() + r.getCash().getTotal());
    }

    @Test
    void pfFileLeavesOutTheIncentiveAndReportsOnlyTheRealLop() {
        // Joined mid-month: 10 days on the rolls, all of them worked, so no loss of pay. Gross includes a
        // 1,200 incentive that is not part of the PF gross wages.
        stub(List.<Object[]>of(slip("8597", "MANI BALAN", "9000", "10", "11200", "842", "7020", "585", "257",
                "0", "0", "0")));
        when(repository.monthlyIncentives(anyString())).thenReturn(List.<Object[]>of(
                new Object[]{"8597", d("1200")}));
        PayrollDocumentsResponse r = service.build("2026-10", null, null, false, null, null);

        assertEquals("100000000001#~#MANI BALAN#~#10000#~#7020#~#7020#~#7020#~#842#~#585#~#257#~#0#~#0",
                r.getPfRows().get(0).getEcrLine());
        assertEquals(0, r.getPfRows().get(0).getNcpDays());
    }

    @Test
    void pfFileReportsLopAsWholeDaysDroppingTheFraction() {
        stub(List.<Object[]>of(slip("8597", "HALF DAY", "9000", "24.5", "8000", "842", "7020", "585", "257",
                "0", "0", "1.5")));
        PayrollDocumentsResponse r = service.build("2026-10", null, null, false, null, null);

        assertEquals(1, r.getPfRows().get(0).getNcpDays());
        assertTrue(r.getPfRows().get(0).getEcrLine().endsWith("#~#257#~#1#~#0"));
    }

    @Test
    void contributionsAreWorkedOutFromTheWholeRupeeWagesInTheFile() {
        // Rows that EPFO rejected: wages 8746 with EE 1049 (12% = 1050), wages 8938 with EPS 744 (8.33% = 745),
        stub(List.<Object[]>of(
                slip("8597", "ROW 28", "9000", "26", "13455", "1049", "8746", "729", "320", "0", "0", "3"),
                slip("9909", "ROW 226", "9000", "26", "9000", "1073", "8938", "744", "329", "0", "0", "1")));
        PayrollDocumentsResponse r = service.build("2026-11", null, null, false, null, null);

        var rows = r.getPfRows().stream().collect(java.util.stream.Collectors.toMap(x -> x.getEmpNo(), x -> x));
        assertEquals(1050, rows.get("8597").getEmployeeContribution());
        assertEquals(729, rows.get("8597").getEpsContribution());
        assertEquals(321, rows.get("8597").getEpfDifference());
        assertEquals(745, rows.get("9909").getEpsContribution());
        assertEquals(328, rows.get("9909").getEpfDifference());
        // The abstract totals what the file says.
        assertEquals(1050 + 1073, r.getPfAbstract().getEmployeeContribution());

        // Wages 7854 where EPS + EPF came to 943 but 12% is 942.
        long[] s = PayrollDocumentService.wholeRupeeShares(7854, 942, 654, 289, d("8.33"));
        assertEquals(942, s[0]);
        assertEquals(654, s[1]);
        assertEquals(288, s[2]);
    }

    @Test
    void aDifferentRateIsNotMistakenForRounding() {
        // 12% of 7020 is 842; an employer share of 700 is another tier, not a rounding gap.
        long[] s = PayrollDocumentService.wholeRupeeShares(7020, 842, 400, 300, d("8.33"));
        assertEquals(842, s[0]);
        assertEquals(400, s[1]);
        assertEquals(300, s[2]);
    }

    @Test
    void memberOver58HasNoEpsSoEpsWagesAreZeroToo() {
        stub(List.<Object[]>of(slip("8597", "OLD MEMBER", "9000", "26", "8000", "842", "7020", "0", "842",
                "0", "0", "0")));
        PayrollDocumentsResponse r = service.build("2026-10", null, null, false, null, null);

        assertEquals("100000000001#~#OLD MEMBER#~#8000#~#7020#~#0#~#7020#~#842#~#0#~#842#~#0#~#0",
                r.getPfRows().get(0).getEcrLine());
    }

    @Test
    void buildsPfAndEsiRowsLikeThePreviousSystem() {
        stub(month());
        PayrollDocumentsResponse r = service.build("2026-10", null, null, false, null, null);

        // First line of the October sample file.
        assertEquals("100000000001#~#TEST MEMBER ONE#~#12600#~#8176#~#8176#~#8176#~#981#~#681#~#300#~#0#~#0",
                r.getPfRows().get(0).getEcrLine());
        assertEquals(17, r.getPfRows().get(1).getNcpDays());

        // Sorted by ESI number; reason 4 above the ceiling, 2 with a last working day.
        assertEquals(List.of("5100000001", "5100000002", "5100000003"),
                r.getEsiRows().stream().map(x -> x.getEsiNo()).toList());
        assertEquals(2, r.getEsiRows().get(0).getReason());
        assertEquals("10/10/2026", r.getEsiRows().get(0).getLastWorkingDay());
        assertEquals(4, r.getEsiRows().get(1).getReason());
        assertEquals(26, r.getEsiRows().get(2).getPaidDays());
    }

    @Test
    void abstractMatchesTheOctoberSample() {
        stub(List.<Object[]>of(slip("1", "ALL", "1", "26", "8316501",
                "651269", "5427550", "434468", "216801", "62668", "8316501")));
        PayrollDocumentsResponse r = service.build("2026-10", null, null, false, null, null);

        assertEquals(27138, r.getPfAbstract().getAdminCharges());
        assertEquals(27138, r.getPfAbstract().getEdliCharges());
        assertEquals(1356814, r.getPfAbstract().getTotal());
        assertEquals(270287, r.getEsiAbstract().getEmployerContribution());
        assertEquals(332955, r.getEsiAbstract().getTotal());
    }

    @Test
    void writesExcelAndHtmlLayouts() throws IOException {
        // Enough employees to need several pages, so the printed layout can be checked by eye.
        List<Object[]> slips = new ArrayList<>(month());
        stub(slips);
        List<Object[]> accounts = new ArrayList<>();
        List<Object[]> numbers = new ArrayList<>();
        accounts.add(account("8597", "000100000000001", "TMBL0000000", "TAMILNAD MERCANTILE BANK LTD"));
        accounts.add(account("9909", "0003000001", "IDIB000N001", "INDIAN BANK"));
        numbers.add(new Object[]{"8597", "100000000001", "5100000003"});
        numbers.add(new Object[]{"9909", "100000000002", "5100000001"});
        for (int i = 0; i < 90; i++) {
            String no = String.valueOf(20000 + i);
            slips.add(slip(no, "LONG TEST EMPLOYEE NAMEXXX " + i, "11110", "22", "11110",
                    "866", "7216", "601", "265", "84", "11110"));
            accounts.add(account(no, "00020000000" + (1000 + i), i % 2 == 0 ? "TMBL0000000" : "IDIB000N001",
                    i % 2 == 0 ? "TAMILNAD MERCANTILE BANK LTD" : "INDIAN BANK"));
            numbers.add(new Object[]{no, "1002000000" + (10 + i), "52000000" + (10 + i)});
        }
        for (int i = 0; i < 40; i++) {
            slips.add(slip(String.valueOf(30000 + i), "CASH TEST EMPLOYEE " + i, "9000", "22", "9000",
                    "0", "0", "0", "0", "0", "0"));
        }
        when(repository.bankAccounts(any())).thenReturn(accounts);
        when(repository.statutoryNumbers(any())).thenReturn(numbers);
        PayrollDocumentsResponse r = service.build("2026-10", null, null, false, null, null);

        PayrollDocumentFileService files = files();
        Path out = Files.createDirectories(Path.of("target", "payroll-documents"));
        for (Document doc : Document.values()) {
            files.requireContent(doc, r);
            Files.writeString(out.resolve(doc.fileStem() + ".html"), files.html(doc, r), StandardCharsets.UTF_8);
            if (doc != Document.PF_ESI_ABSTRACT) {
                Files.write(out.resolve(doc.fileStem() + ".xlsx"), files.excel(doc, r));
            }
        }

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(files.excel(Document.BANK_NEFT, r)))) {
            Sheet s = wb.getSheetAt(0);
            assertEquals("IFSC_Code", s.getRow(1).getCell(7).getStringCellValue());
            assertEquals("000100000000001", s.getRow(2).getCell(4).getStringCellValue());
            assertEquals(r.getNeft().getTotal(),
                    (long) s.getRow(s.getLastRowNum()).getCell(5).getNumericCellValue());
        }
        assertThrows(ValidationException.class, () -> files.excel(Document.PF_ESI_ABSTRACT, r));
    }

    @Test
    void rejectsBadMonthAndSalaryDays() {
        assertThrows(ValidationException.class, () -> service.build("10-2026", null, null, false, null, null));
        assertThrows(ValidationException.class, () -> service.build("2026-02", null, null, false, 31, null));
    }
}
