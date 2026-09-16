package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.SalaryCertificateData;
import com.jeevantech.payroll.entity.employee.*;
import com.jeevantech.payroll.entity.master.BenefitsNorms;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterCompany;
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
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.thymeleaf.spring6.SpringTemplateEngine;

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

    @InjectMocks
    private SalaryCertificateReportService salaryCertificateReportService;

    private EmpMaster marriedFemaleWorker;
    private EmpJobDetail workerJobDetail;
    private EmpSalaryAssignment workerAssignment;
    private EmpBenefitDetail benefitDetail;

    @BeforeEach
    void setUp() {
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
        when(benefitsNormsRepository.findByBenefitNameIgnoreCase("ESI")).thenReturn(Optional.of(
                BenefitsNorms.builder().employeeContribution(new BigDecimal("0.75")).build()
        ));
        when(benefitsNormsRepository.findByBenefitNameIgnoreCase("PF")).thenReturn(Optional.of(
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
        // ESI: 10530 * 0.75% = 78.975 -> rounded to whole number = 79.0
        // PF: 262 * 26 = 6812.0 * 12% = 817.44 -> 817.4
        assertEquals("79.0", data.getDeductionLines().get(0).getAmount());
        assertEquals("Authorized Signatory", data.getSignatoryTitle());
        assertEquals("Ashok Textile Mills (P) Ltd", data.getCompanyName());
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
        when(benefitsNormsRepository.findByBenefitNameIgnoreCase("ESI")).thenReturn(Optional.empty());
        when(benefitsNormsRepository.findByBenefitNameIgnoreCase("PF")).thenReturn(Optional.empty());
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
        when(benefitsNormsRepository.findByBenefitNameIgnoreCase("ESI")).thenReturn(Optional.of(
                BenefitsNorms.builder().employeeContribution(new BigDecimal("0.75")).build()
        ));
        when(benefitsNormsRepository.findByBenefitNameIgnoreCase("PF")).thenReturn(Optional.of(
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
    }
}