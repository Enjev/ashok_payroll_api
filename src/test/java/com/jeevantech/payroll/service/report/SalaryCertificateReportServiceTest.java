package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.SalaryCertificateData;
import com.jeevantech.payroll.entity.employee.*;
import com.jeevantech.payroll.entity.master.BenefitsNorms;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable;
import com.jeevantech.payroll.repository.employee.*;
import com.jeevantech.payroll.repository.master.BenefitsNormsRepository;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import com.jeevantech.payroll.service.salary.engine.BenefitNormsResolver;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SalaryCertificateReportServiceTest {

    @Mock
    private EmpMasterRepository empMasterRepository;

    @Mock
    private EmpJobDetailRepository empJobDetailRepository;

    @Mock
    private EmpContactDetailRepository empContactDetailRepository;

    @Mock
    private EmpBenefitDetailRepository empBenefitDetailRepository;

    @Mock
    private EmpSalaryAssignmentRepository empSalaryAssignmentRepository;

    @Mock
    private MasterCompanyRepository masterCompanyRepository;

    @Mock
    private BenefitsNormsRepository benefitsNormsRepository;

    @Mock
    private MasterCommonLookupRepository lookupRepository;

    @Mock
    private SpringTemplateEngine templateEngine;

    @Mock
    private ReportRenderer reportRenderer;

    private SalaryCertificateReportService salaryCertificateReportService;

    private EmpMaster marriedFemaleWorker;
    private EmpJobDetail workerJobDetail;
    private EmpSalaryAssignment workerAssignment;
    private EmpBenefitDetail benefitDetail;

    @BeforeEach
    void setUp() {
        salaryCertificateReportService = new SalaryCertificateReportService(
                empMasterRepository, empJobDetailRepository, empContactDetailRepository,
                empBenefitDetailRepository, empSalaryAssignmentRepository, masterCompanyRepository,
                new BenefitNormsResolver(benefitsNormsRepository), lookupRepository, templateEngine, reportRenderer);
        marriedFemaleWorker = EmpMaster.builder()
                .empNo("10063")
                .empName("VALARMATHI.K")
                .gender("Female")
                .maritalStatus("Married")
                .status("ACTIVE")
                .build();

        MasterCommonLookup desig = new MasterCommonLookup();
        desig.setLookupValue("Preparatory Operator");

        MasterSalaryCategory workerCategory = MasterSalaryCategory.builder()
                .id(1)
                .categoryName("Worker")
                .build();

        workerJobDetail = EmpJobDetail.builder()
                .employee(marriedFemaleWorker)
                .designation(desig)
                .salaryCategory(workerCategory)
                .build();

        List<SalaryAssignmentVariable> vars = new ArrayList<>();
        vars.add(SalaryAssignmentVariable.builder()
                .variableName("Basic+DA")
                .calculatedAmount(new BigDecimal("262.00"))
                .build());
        vars.add(SalaryAssignmentVariable.builder()
                .variableName("HRA")
                .calculatedAmount(new BigDecimal("101.00"))
                .build());
        vars.add(SalaryAssignmentVariable.builder()
                .variableName("WA & Incentive")
                .calculatedAmount(new BigDecimal("42.00"))
                .build());

        workerAssignment = EmpSalaryAssignment.builder()
                .employee(marriedFemaleWorker)
                .salaryCategory(workerCategory)
                .basicSalary(new BigDecimal("405.00"))
                .status("ACTIVE")
                .variables(vars)
                .build();

        benefitDetail = EmpBenefitDetail.builder()
                .employee(marriedFemaleWorker)
                .isEsi(true)
                .isPf(true)
                .build();
    }

    @Test
    @DisplayName("Should build Worker salary certificate with Mrs. prefix, 26-day earnings, rounded ESI and decimal PF")
    void testBuildSalaryCertificateData_Worker() {
        when(empMasterRepository.findById("10063")).thenReturn(Optional.of(marriedFemaleWorker));
        when(empJobDetailRepository.findByEmployee_EmpNo("10063")).thenReturn(Optional.of(workerJobDetail));
        when(empBenefitDetailRepository.findByEmployee_EmpNo("10063")).thenReturn(Optional.of(benefitDetail));
        when(empSalaryAssignmentRepository.findByEmployee_EmpNoOrderByEffectiveDateDesc("10063"))
                .thenReturn(List.of(workerAssignment));
        when(masterCompanyRepository.findByIsActiveTrue()).thenReturn(List.of(
                MasterCompany.builder().companyName("Ashok Textile Mills (P) Ltd").build()
        ));
        when(benefitsNormsRepository.findEffectiveFor(org.mockito.ArgumentMatchers.eq("ESI"), org.mockito.ArgumentMatchers.any(java.time.LocalDate.class))).thenReturn(java.util.List.of(
                BenefitsNorms.builder().employeeContribution(new BigDecimal("0.75")).build()
        ));
        when(benefitsNormsRepository.findEffectiveFor(org.mockito.ArgumentMatchers.eq("PF"), org.mockito.ArgumentMatchers.any(java.time.LocalDate.class))).thenReturn(java.util.List.of(
                BenefitsNorms.builder().employeeContribution(new BigDecimal("12.00")).build()
        ));
        when(empContactDetailRepository.findFirstByEmployee_EmpNoOrderByIsPrimaryDesc("10063"))
                .thenReturn(Optional.empty());

        SalaryCertificateData data = salaryCertificateReportService.buildSalaryCertificateData("10063");

        assertNotNull(data);
        assertEquals("Mrs.", data.getEmployeePrefix());
        assertEquals("VALARMATHI.K", data.getEmployeeName());
        assertEquals("Preparatory Operator", data.getDesignation());
        assertTrue(data.isWorker());
        assertEquals("getting wages Rs.405/- Per Day.", data.getWageRateStatement());
        assertEquals("405", data.getTotalScale());
        assertEquals("10,530.0", data.getTotalEarnings());
        // ESI base: (262 Basic+DA + 101 HRA) * 26 = 9,438.0 * 0.75% = 70.785 -> 71.0 (WA 42 is excluded from ESI)
        // PF base: 262 * 26 = 6,812.0 * 12% = 817.44 -> 817.0
        assertEquals("71.0", data.getDeductionLines().get(0).getAmount());
        assertEquals("817.0", data.getDeductionLines().get(1).getAmount());
        assertEquals("888.0", data.getTotalDeductions());
        assertEquals("9,642.0", data.getNetPaid());
        assertEquals("Authorized Signatory", data.getSignatoryTitle());
        assertEquals("Ashok Textile Mills (P) Ltd", data.getCompanyName());
    }


    @Test
    @DisplayName("Should calculate variable-based ESI and PF matching Employee 10187 specifications")
    void testBuildSalaryCertificateData_Employee10187_VariableBasedStatutory() {
        EmpMaster emp10187 = EmpMaster.builder()
                .empNo("10187")
                .empName("MARIMUTHU.K")
                .gender("Male")
                .maritalStatus("Married")
                .status("ACTIVE")
                .build();

        MasterCommonLookup desig = new MasterCommonLookup();
        desig.setLookupValue("Winding S/F");

        MasterSalaryCategory workerCategory = MasterSalaryCategory.builder()
                .id(1)
                .categoryName("Worker")
                .build();

        EmpJobDetail job = EmpJobDetail.builder()
                .employee(emp10187)
                .designation(desig)
                .salaryCategory(workerCategory)
                .build();

        EmpBenefitDetail benefit = EmpBenefitDetail.builder()
                .employee(emp10187)
                .isEsi(true)
                .isPf(true)
                .build();

        // Master variables with statutory flags
        MasterVariable mvBasic = new MasterVariable();
        mvBasic.setId(1);
        mvBasic.setVariableName("Basic");
        mvBasic.setType(0);
        mvBasic.setPf(true);
        mvBasic.setEsi(true);

        MasterVariable mvDa = new MasterVariable();
        mvDa.setId(2);
        mvDa.setVariableName("DA");
        mvDa.setType(0);
        mvDa.setPf(true);
        mvDa.setEsi(true);

        MasterVariable mvHra = new MasterVariable();
        mvHra.setId(3);
        mvHra.setVariableName("HRA");
        mvHra.setType(0);
        mvHra.setPf(false);
        mvHra.setEsi(true);

        MasterVariable mvWa = new MasterVariable();
        mvWa.setId(4);
        mvWa.setVariableName("WA");
        mvWa.setType(0);
        mvWa.setPf(false);
        mvWa.setEsi(false); // WA is NOT ESI eligible

        MasterVariable mvSi = new MasterVariable();
        mvSi.setId(5);
        mvSi.setVariableName("SI");
        mvSi.setType(0);
        mvSi.setPf(false);
        mvSi.setEsi(true);

        List<SalaryAssignmentVariable> vars = new ArrayList<>();
        vars.add(SalaryAssignmentVariable.builder()
                .variable(mvBasic)
                .variableName("Basic")
                .calculatedAmount(new BigDecimal("157.50"))
                .build());
        vars.add(SalaryAssignmentVariable.builder()
                .variable(mvDa)
                .variableName("DA")
                .calculatedAmount(new BigDecimal("135.00"))
                .build());
        vars.add(SalaryAssignmentVariable.builder()
                .variable(mvHra)
                .variableName("HRA")
                .calculatedAmount(new BigDecimal("112.50"))
                .build());
        vars.add(SalaryAssignmentVariable.builder()
                .variable(mvWa)
                .variableName("WA")
                .calculatedAmount(new BigDecimal("22.50"))
                .build());
        vars.add(SalaryAssignmentVariable.builder()
                .variable(mvSi)
                .variableName("SI")
                .calculatedAmount(new BigDecimal("22.50"))
                .build());

        EmpSalaryAssignment assignment = EmpSalaryAssignment.builder()
                .employee(emp10187)
                .salaryCategory(workerCategory)
                .basicSalary(new BigDecimal("450.00"))
                .status("ACTIVE")
                .variables(vars)
                .build();

        when(empMasterRepository.findById("10187")).thenReturn(Optional.of(emp10187));
        when(empJobDetailRepository.findByEmployee_EmpNo("10187")).thenReturn(Optional.of(job));
        when(empBenefitDetailRepository.findByEmployee_EmpNo("10187")).thenReturn(Optional.of(benefit));
        when(empSalaryAssignmentRepository.findByEmployee_EmpNoOrderByEffectiveDateDesc("10187"))
                .thenReturn(List.of(assignment));
        when(masterCompanyRepository.findByIsActiveTrue()).thenReturn(List.of(
                MasterCompany.builder().companyName("Ashok Textile Mills (P) Ltd").build()
        ));
        when(benefitsNormsRepository.findEffectiveFor(org.mockito.ArgumentMatchers.eq("ESI"), org.mockito.ArgumentMatchers.any(java.time.LocalDate.class))).thenReturn(java.util.List.of(
                BenefitsNorms.builder().employeeContribution(new BigDecimal("0.75")).build()
        ));
        when(benefitsNormsRepository.findEffectiveFor(org.mockito.ArgumentMatchers.eq("PF"), org.mockito.ArgumentMatchers.any(java.time.LocalDate.class))).thenReturn(java.util.List.of(
                BenefitsNorms.builder().employeeContribution(new BigDecimal("12.00")).build()
        ));
        when(empContactDetailRepository.findFirstByEmployee_EmpNoOrderByIsPrimaryDesc("10187"))
                .thenReturn(Optional.empty());

        SalaryCertificateData data = salaryCertificateReportService.buildSalaryCertificateData("10187");

        assertNotNull(data);
        assertEquals("Mr.", data.getEmployeePrefix());
        assertEquals("MARIMUTHU.K", data.getEmployeeName());
        assertEquals("Winding S/F", data.getDesignation());
        assertTrue(data.isWorker());
        assertEquals("getting wages Rs.450/- Per Day.", data.getWageRateStatement());
        assertEquals("450", data.getTotalScale());
        assertEquals("11,700.0", data.getTotalEarnings());

        // Earnings lines verification: dynamically fetched from master_variable
        assertEquals(5, data.getEarningsLines().size());
        assertEquals("Basic", data.getEarningsLines().get(0).getParticulars());
        assertEquals("157.5", data.getEarningsLines().get(0).getScale());
        assertEquals("4,095.0", data.getEarningsLines().get(0).getAmount());

        assertEquals("DA", data.getEarningsLines().get(1).getParticulars());
        assertEquals("135", data.getEarningsLines().get(1).getScale());
        assertEquals("3,510.0", data.getEarningsLines().get(1).getAmount());

        assertEquals("HRA", data.getEarningsLines().get(2).getParticulars());
        assertEquals("112.5", data.getEarningsLines().get(2).getScale());
        assertEquals("2,925.0", data.getEarningsLines().get(2).getAmount());

        assertEquals("WA", data.getEarningsLines().get(3).getParticulars());
        assertEquals("22.5", data.getEarningsLines().get(3).getScale());
        assertEquals("585.0", data.getEarningsLines().get(3).getAmount());

        assertEquals("SI", data.getEarningsLines().get(4).getParticulars());
        assertEquals("22.5", data.getEarningsLines().get(4).getScale());
        assertEquals("585.0", data.getEarningsLines().get(4).getAmount());

        // Deduction lines verification:
        // PF Base: (157.5 + 135.0) * 26 = 7,605.0. PF @ 12% = 912.6 -> 913.0
        // ESI Base: (157.5 + 135.0 + 112.5 + 22.5) * 26 = 11,115.0 (excluding WA = 585.0). ESI @ 0.75% = 83.3625 -> 84.0 (ESI rounds up)
        assertEquals(2, data.getDeductionLines().size());
        assertEquals("ESI", data.getDeductionLines().get(0).getParticulars());
        assertEquals("84.0", data.getDeductionLines().get(0).getAmount());

        assertEquals("PF", data.getDeductionLines().get(1).getParticulars());
        assertEquals("913.0", data.getDeductionLines().get(1).getAmount());

        // Totals
        assertEquals("997.0", data.getTotalDeductions());
        assertEquals("10,703.0", data.getNetPaid());
    }

    @Test
    @DisplayName("Should display Miss for unmarried female and 0.0 deductions when benefits not eligible")
    void testBuildSalaryCertificateData_UnmarriedFemale_NoBenefits() {
        EmpMaster unmarriedFemale = EmpMaster.builder()
                .empNo("10064")
                .empName("PRIYA.M")
                .gender("Female")
                .maritalStatus("Single")
                .status("ACTIVE")
                .build();

        EmpBenefitDetail noBenefits = EmpBenefitDetail.builder()
                .employee(unmarriedFemale)
                .isEsi(false)
                .isPf(false)
                .build();

        MasterSalaryCategory staffCategory = MasterSalaryCategory.builder()
                .id(2)
                .categoryName("Staff")
                .build();

        EmpJobDetail staffJob = EmpJobDetail.builder()
                .employee(unmarriedFemale)
                .salaryCategory(staffCategory)
                .build();

        EmpSalaryAssignment staffAssignment = EmpSalaryAssignment.builder()
                .employee(unmarriedFemale)
                .salaryCategory(staffCategory)
                .basicSalary(new BigDecimal("20000.00"))
                .status("ACTIVE")
                .build();

        when(empMasterRepository.findById("10064")).thenReturn(Optional.of(unmarriedFemale));
        when(empJobDetailRepository.findByEmployee_EmpNo("10064")).thenReturn(Optional.of(staffJob));
        when(empBenefitDetailRepository.findByEmployee_EmpNo("10064")).thenReturn(Optional.of(noBenefits));
        when(empSalaryAssignmentRepository.findByEmployee_EmpNoOrderByEffectiveDateDesc("10064"))
                .thenReturn(List.of(staffAssignment));
        when(masterCompanyRepository.findByIsActiveTrue()).thenReturn(List.of(
                MasterCompany.builder().companyName("Ashok Textile Mills (P) Ltd").build()
        ));
        when(empContactDetailRepository.findFirstByEmployee_EmpNoOrderByIsPrimaryDesc("10064"))
                .thenReturn(Optional.empty());

        SalaryCertificateData data = salaryCertificateReportService.buildSalaryCertificateData("10064");

        assertNotNull(data);
        assertEquals("Miss", data.getEmployeePrefix());
        assertFalse(data.isWorker());
        assertEquals("getting Salary Rs.20,000/- Per Month.", data.getWageRateStatement());
        assertEquals("0.0", data.getDeductionLines().get(0).getAmount()); // ESI
        assertEquals("0.0", data.getDeductionLines().get(1).getAmount()); // PF
    }

    @Test
    @DisplayName("Should generate valid PDF using PDFBox fallback when Gotenberg fails")
    void testGenerateSalaryCertificatePdf_Fallback() {
        when(empMasterRepository.findById("10063")).thenReturn(Optional.of(marriedFemaleWorker));
        when(empJobDetailRepository.findByEmployee_EmpNo("10063")).thenReturn(Optional.of(workerJobDetail));
        when(empBenefitDetailRepository.findByEmployee_EmpNo("10063")).thenReturn(Optional.of(benefitDetail));
        when(empSalaryAssignmentRepository.findByEmployee_EmpNoOrderByEffectiveDateDesc("10063"))
                .thenReturn(List.of(workerAssignment));
        when(masterCompanyRepository.findByIsActiveTrue()).thenReturn(List.of(
                MasterCompany.builder().companyName("Ashok Textile Mills (P) Ltd").build()
        ));
        when(benefitsNormsRepository.findEffectiveFor(org.mockito.ArgumentMatchers.eq("ESI"), org.mockito.ArgumentMatchers.any(java.time.LocalDate.class))).thenReturn(java.util.List.of(
                BenefitsNorms.builder().employeeContribution(new BigDecimal("0.75")).build()
        ));
        when(benefitsNormsRepository.findEffectiveFor(org.mockito.ArgumentMatchers.eq("PF"), org.mockito.ArgumentMatchers.any(java.time.LocalDate.class))).thenReturn(java.util.List.of(
                BenefitsNorms.builder().employeeContribution(new BigDecimal("12.00")).build()
        ));
        when(empContactDetailRepository.findFirstByEmployee_EmpNoOrderByIsPrimaryDesc("10063"))
                .thenReturn(Optional.empty());

        when(templateEngine.process(eq("reports/salary-certificate"), any())).thenReturn("<html>dummy</html>");
        when(reportRenderer.renderToPdf(any(), any())).thenThrow(new RuntimeException("Gotenberg offline"));

        byte[] pdf = salaryCertificateReportService.generateSalaryCertificatePdf("10063");

        assertNotNull(pdf);
        assertTrue(pdf.length > 100);
        assertEquals('%', (char) pdf[0]);
        assertEquals('P', (char) pdf[1]);
        assertEquals('D', (char) pdf[2]);
        assertEquals('F', (char) pdf[3]);

        // Regression guard: the disclaimer must also be present on the PDFBox fallback output
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertEquals(1, doc.getNumberOfPages(), "Certificate must stay on a single page");
            // Line-wrapped in the PDF, so compare on whitespace-normalised text
            String text = new PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
            assertTrue(text.contains("Important Note / Disclaimer"),
                    "Fallback PDF must contain the disclaimer heading");
            assertTrue(text.contains(SalaryCertificateReportService.DISCLAIMER_BODY.replaceAll("\\s+", " ")),
                    "Fallback PDF must contain the full disclaimer paragraph verbatim");
        } catch (Exception e) {
            fail("Failed to read back fallback PDF: " + e.getMessage());
        }
    }

    @Test
    @DisplayName("Rendered certificate template should carry the Important Note / Disclaimer block after the salary table")
    void testTemplateRendersDisclaimerBlock() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        resolver.setCacheable(false);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);

        SalaryCertificateData data = SalaryCertificateData.builder()
                .certificateDate("08.07.2022")
                .employeePrefix("Mrs.")
                .employeeName("VALARMATHI.K")
                .empNo("10063")
                .designation("Preparatory Operator")
                .worker(true)
                .wageRateStatement("getting wages Rs.405/- Per Day.")
                .earningsLines(List.of(
                        SalaryCertificateData.LineItem.builder()
                                .particulars("Basic+DA").scale("262").amount("6,812.0").build()))
                .deductionLines(List.of(
                        SalaryCertificateData.LineItem.builder()
                                .particulars("ESI").scale("").amount("79.0").build()))
                .totalScale("405")
                .totalEarnings("10,530.0")
                .totalDeductions("896.0")
                .netPaid("9,634.0")
                .companyName("Ashok Textile Mills (P) Ltd")
                .signatoryName("")
                .signatoryTitle("Authorized Signatory")
                .recipientAddressLines(List.of("No:7/369,Mettupatti,"))
                .build();

        Context ctx = new Context();
        ctx.setVariable("data", data);

        String html = engine.process("reports/salary-certificate", ctx);

        assertNotNull(html);
        assertTrue(html.contains("Important Note / Disclaimer"),
                "Rendered HTML must contain the disclaimer heading");
        assertTrue(html.contains("This certificate is issued at the employee&rsquo;s request based on company records "
                        + "as of the date of issue and is intended for salary/income verification only."),
                "Rendered HTML must contain the first disclaimer sentence verbatim");
        assertTrue(html.contains("It does not guarantee continued employment, future salary, benefits, or any other "
                        + "payment, nor does it create any financial liability or obligation for the company."),
                "Rendered HTML must contain the second disclaimer sentence verbatim");
        assertTrue(html.contains("Any third party relying on this certificate should independently verify the "
                        + "information with the company."),
                "Rendered HTML must contain the third disclaimer sentence verbatim");
        assertTrue(html.contains("disclaimer-box"), "Disclaimer must use the disclaimer-box styling");

        int disclaimerIdx = html.indexOf("Important Note / Disclaimer");
        assertTrue(disclaimerIdx > html.indexOf("</table>"),
                "Disclaimer must appear after the salary details table");
        assertTrue(disclaimerIdx < html.indexOf("footer-section clearfix"),
                "Disclaimer must appear before the signatory block");
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  Where the addressee sits relative to the signature
    //
    //  On the issued certificate the company signs off first and the addressee follows UNDERNEATH
    //  that signature. The two must never share a line: side by side, the employee's name and
    //  address sit level with "Authorized Signatory" and the page reads as though the employee had
    //  countersigned their own salary certificate.
    //
    //  This is guarded on BOTH renderers because it has already gone wrong asymmetrically. The
    //  Thymeleaf template was corrected while the PDFBox fallback kept drawing the two blocks off
    //  the same y at x=50 and x=360, so the same certificate came out in two different shapes
    //  depending only on whether Gotenberg happened to be reachable.
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("Template puts the addressee below the signatory, with neither floated onto one line")
    void templatePutsAddresseeBelowSignatory() {
        String html = renderTemplate();

        int signatoryIdx = html.indexOf("signatory-box");
        int toIdx = html.indexOf("class=\"to-box\"");
        assertTrue(signatoryIdx >= 0, "the signatory block must be rendered");
        assertTrue(toIdx >= 0, "the addressee block must be rendered");
        assertTrue(signatoryIdx < toIdx,
                "the addressee must come after the signatory, so it prints below it");

        // Document order alone is not enough: a float would pull the addressee back up alongside
        // the signature however the markup is ordered.
        assertFalse(html.matches("(?s).*\\.to-box\\s*\\{[^}]*float\\s*:.*"),
                "the addressee must not float — that is what put it level with the signature");
        assertFalse(html.matches("(?s).*\\.signatory-box\\s*\\{[^}]*float\\s*:.*"),
                "the signatory must not float");
        assertTrue(html.matches("(?s).*\\.to-box\\s*\\{[^}]*clear\\s*:\\s*both.*"),
                "the addressee must clear the block above it");
    }

    @Test
    @DisplayName("Fallback PDF also puts the addressee below the signatory, not beside it")
    void fallbackPutsAddresseeBelowSignatory() throws Exception {
        byte[] pdf = renderFallbackPdf();

        try (PDDocument doc = Loader.loadPDF(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            // Read in GEOMETRIC order rather than the order the drawing calls happen to run in,
            // which is the only way this asserts anything about the printed page: drawing the
            // signature first would satisfy a content-stream-ordered read even with both blocks
            // side by side on the same line.
            stripper.setSortByPosition(true);
            String text = stripper.getText(doc);

            int signatoryIdx = text.indexOf("Authorized Signatory");
            int toIdx = text.lastIndexOf("\nTo");
            assertTrue(signatoryIdx >= 0, "the fallback must print the signatory title");
            assertTrue(toIdx >= 0, "the fallback must print the To block");
            assertTrue(signatoryIdx < toIdx,
                    "the addressee must appear below the signatory on the page, not level with it");
        }
    }

    /** The stubbing the fallback path needs, and the fallback PDF for employee 10063. */
    private byte[] renderFallbackPdf() {
        when(empMasterRepository.findById("10063")).thenReturn(Optional.of(marriedFemaleWorker));
        when(empJobDetailRepository.findByEmployee_EmpNo("10063")).thenReturn(Optional.of(workerJobDetail));
        when(empBenefitDetailRepository.findByEmployee_EmpNo("10063")).thenReturn(Optional.of(benefitDetail));
        when(empSalaryAssignmentRepository.findByEmployee_EmpNoOrderByEffectiveDateDesc("10063"))
                .thenReturn(List.of(workerAssignment));
        when(masterCompanyRepository.findByIsActiveTrue()).thenReturn(List.of(
                MasterCompany.builder().companyName("Ashok Textile Mills (P) Ltd").build()
        ));
        when(benefitsNormsRepository.findEffectiveFor(org.mockito.ArgumentMatchers.eq("ESI"), org.mockito.ArgumentMatchers.any(java.time.LocalDate.class))).thenReturn(java.util.List.of(
                BenefitsNorms.builder().employeeContribution(new BigDecimal("0.75")).build()
        ));
        when(benefitsNormsRepository.findEffectiveFor(org.mockito.ArgumentMatchers.eq("PF"), org.mockito.ArgumentMatchers.any(java.time.LocalDate.class))).thenReturn(java.util.List.of(
                BenefitsNorms.builder().employeeContribution(new BigDecimal("12.00")).build()
        ));
        when(empContactDetailRepository.findFirstByEmployee_EmpNoOrderByIsPrimaryDesc("10063"))
                .thenReturn(Optional.empty());
        when(templateEngine.process(eq("reports/salary-certificate"), any())).thenReturn("<html>dummy</html>");
        when(reportRenderer.renderToPdf(any(), any())).thenThrow(new RuntimeException("Gotenberg offline"));

        return salaryCertificateReportService.generateSalaryCertificatePdf("10063");
    }

    /** Renders the real production template with representative data. */
    private static String renderTemplate() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        resolver.setCacheable(false);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);

        SalaryCertificateData data = SalaryCertificateData.builder()
                .certificateDate("20.09.2026")
                .employeePrefix("Mrs.")
                .employeeName("CHANDRA MANIVANNAN")
                .empNo("10063")
                .designation("Fabric Roll Winding")
                .worker(true)
                .wageRateStatement("getting wages Rs.545/- Per Day.")
                .earningsLines(List.of(
                        SalaryCertificateData.LineItem.builder()
                                .particulars("Basic+DA").scale("354.2").amount("9,210.5").build()))
                .deductionLines(List.of(
                        SalaryCertificateData.LineItem.builder()
                                .particulars("ESI").scale("").amount("106.0").build()))
                .totalScale("545")
                .totalEarnings("14,170.0")
                .totalDeductions("1,211.3")
                .netPaid("12,958.7")
                .companyName("Ashok Textile Mills (P) Ltd")
                .signatoryName("")
                .signatoryTitle("Authorized Signatory")
                .recipientAddressLines(List.of("4/B,,Thuraiyur Main", "Namakkal - 637013"))
                .build();

        Context ctx = new Context();
        ctx.setVariable("data", data);
        return engine.process("reports/salary-certificate", ctx);
    }
}
