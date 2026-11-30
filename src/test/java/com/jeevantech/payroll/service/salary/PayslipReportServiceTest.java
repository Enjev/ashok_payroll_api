package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.salary.EmpPayslip;
import com.jeevantech.payroll.entity.salary.EmpPayslipLine;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.salary.EmpPayslipRepository;
import com.jeevantech.payroll.service.report.ReportRenderer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("PayslipReportService — Dynamic earnings, scale formatting and PDF rendering tests")
class PayslipReportServiceTest {

    @Mock
    private EmpPayslipRepository payslipRepository;

    @Mock
    private EmpMasterRepository empMasterRepository;

    @Mock
    private com.jeevantech.payroll.repository.employee.EmpBenefitDetailRepository benefitDetailRepository;

    @Mock
    private MasterCompanyRepository companyRepository;

    @Mock
    private SpringTemplateEngine templateEngine;

    @Mock
    private ReportRenderer reportRenderer;

    @InjectMocks
    private PayslipReportService service;

    private EmpMaster employee;
    private MasterCompany company;
    private EmpPayslip slip;

    @BeforeEach
    void setUp() {
        MasterCommonLookup designation = new MasterCommonLookup();
        designation.setLookupValue("Senior Technician");

        EmpJobDetail jobDetail = new EmpJobDetail();
        jobDetail.setDesignation(designation);
        jobDetail.setDateOfJoining(LocalDate.of(2023, 1, 15));

        employee = new EmpMaster();
        employee.setEmpNo("10063");
        employee.setEmpName("John Doe");
        employee.setJobDetail(jobDetail);
        employee.setDob(LocalDate.of(1995, 5, 20));

        company = new MasterCompany();
        company.setCompanyName("Jeevan Technologies");

        slip = EmpPayslip.builder()
                .id(101L)
                .employee(employee)
                .payMonth("2026-08")
                .paidWeight(new BigDecimal("20.00"))
                .paidDays(new BigDecimal("20.00"))
                .holidayDays(new BigDecimal("1.00"))
                .paidLeaveDays(new BigDecimal("0.00"))
                .grossEarnings(new BigDecimal("3000.00"))
                .totalDeductions(new BigDecimal("500.00"))
                .netPay(new BigDecimal("2500.00"))
                .lines(new ArrayList<>())
                .build();
    }

    // ── Present days: attended days only ──────────────────────────────────────────

    @Test
    @DisplayName("present days shows attended days only, not paid leave, holidays or week-offs")
    void presentDays_ExcludesLeaveAndHolidays() {
        // 18 attended + 4 week-off + 2 holiday + 2 paid leave = 26 paid
        slip.setWorkedDays(new BigDecimal("18.00"));
        slip.setPaidWeight(new BigDecimal("26.00"));
        slip.setPaidDays(new BigDecimal("26.00"));
        slip.setPaidLeaveDays(new BigDecimal("2.00"));
        slip.setHolidayDays(new BigDecimal("2.00"));

        PayslipReportData data = service.buildData(slip);

        assertEquals("18", data.getPresentDays());
        assertEquals("2", data.getNationalHolidayDays());
    }

    @Test
    @DisplayName("present days for a mid-month joiner is their attended days inside their own period")
    void presentDays_MidMonthJoiner() {
        // joined on the 16th: 10 attended of the 15 days in their period; the first 15 days are not theirs
        slip.setWorkedDays(new BigDecimal("10.00"));
        slip.setPaidWeight(new BigDecimal("15.00"));
        slip.setPaidDays(new BigDecimal("15.00"));

        assertEquals("10", service.buildData(slip).getPresentDays());
    }

    @Test
    @DisplayName("an older slip with no worked-days snapshot keeps its paid figure")
    void presentDays_OlderSlipFallsBack() {
        slip.setWorkedDays(null);
        assertEquals("20", service.buildData(slip).getPresentDays());
    }

    // ── 1. Scale Calculation Tests (Per-day rate formatting & 2 decimals) ─────────

    @Test
    @DisplayName("scale: calculates earned / paidDays to 2 decimal places and retains trailing zeros")
    void scale_FormatsToTwoDecimalPlaces_PreservingTrailingZeros() {
        // Even division: 1000 / 20 = 50.00 (must NOT be '50' or '50.0')
        assertEquals("50.00", service.scale(new BigDecimal("1000.00"), new BigDecimal("20.00")));
        assertEquals("50.00", service.scale(new BigDecimal("1000"), new BigDecimal("20")));

        // Decimal results with HALF_UP rounding
        assertEquals("33.33", service.scale(new BigDecimal("100.00"), new BigDecimal("3")));
        assertEquals("66.67", service.scale(new BigDecimal("200.00"), new BigDecimal("3")));

        // Exact 2-decimal preservation
        assertEquals("12.34", service.scale(new BigDecimal("123.40"), new BigDecimal("10")));
        assertEquals("12.35", service.scale(new BigDecimal("123.456"), new BigDecimal("10")));
    }

    @Test
    @DisplayName("scale: returns empty string when earned amount or paid days is zero, null, or negative")
    void scale_ReturnsEmptyString_WhenZeroOrNullOrNegative() {
        assertEquals("", service.scale(BigDecimal.ZERO, new BigDecimal("20")));
        assertEquals("", service.scale(null, new BigDecimal("20")));
        assertEquals("", service.scale(new BigDecimal("1000"), BigDecimal.ZERO));
        assertEquals("", service.scale(new BigDecimal("1000"), null));
        assertEquals("", service.scale(new BigDecimal("-100"), new BigDecimal("20")));
    }

    // ── 2. Total Scale Calculation Tests ─────────────────────────────────────────

    @Test
    @DisplayName("scaleTotal: sums the per-day scale of salary components only, not incentives")
    void scaleTotal_SumsSalaryComponentsOnly() {
        slip.setLines(List.of(
                EmpPayslipLine.builder().variableName("Basic").lineType("EARNING").amount(new BigDecimal("1000.00")).build(),
                EmpPayslipLine.builder().variableName("HRA").lineType("EARNING").amount(new BigDecimal("500.00")).build(),
                EmpPayslipLine.builder().variableName("Attendance Incentive").lineType("EARNING").amount(new BigDecimal("400.00")).build()));
        // 1000/20 + 500/20 = 75.00; the incentive adds nothing
        assertEquals("75.00", service.scaleTotal(slip));

        // Falls back to paidDays when paidWeight is null: 1500/25 = 60.00
        slip.setPaidWeight(null);
        slip.setPaidDays(new BigDecimal("25.00"));
        assertEquals("60.00", service.scaleTotal(slip));
    }

    @Test
    @DisplayName("scale: MONTHLY employees show the full monthly amount, not the per-day rate")
    void scale_Monthly_ShowsUnproratedMonthlyAmount() {
        slip.setSalaryType("MONTHLY");
        slip.setPaidWeight(new BigDecimal("29.00"));
        slip.setDenominatorDays(30);
        slip.setLines(List.of(
                EmpPayslipLine.builder().variableName("Basic").lineType("EARNING").amount(new BigDecimal("8796.67")).build(),
                EmpPayslipLine.builder().variableName("DA").lineType("EARNING").amount(new BigDecimal("7540.00")).build()));

        List<PayslipReportData.Line> earnings = service.buildEarnings(slip);
        assertEquals("9100.00", earnings.get(0).getScale());
        assertEquals("7800.00", earnings.get(1).getScale());
        assertEquals("16900.00", service.scaleTotal(slip));
    }

    @Test
    @DisplayName("scaleTotal: returns empty string when there are no salary components or paid days is zero")
    void scaleTotal_ReturnsEmptyString_WhenZeroOrNull() {
        slip.setLines(List.of(
                EmpPayslipLine.builder().variableName("Attendance Incentive").lineType("EARNING").amount(new BigDecimal("400.00")).build()));
        assertEquals("", service.scaleTotal(slip));

        slip.setLines(List.of(
                EmpPayslipLine.builder().variableName("Basic").lineType("EARNING").amount(new BigDecimal("1000.00")).build()));
        slip.setPaidWeight(BigDecimal.ZERO);
        slip.setPaidDays(null);
        assertEquals("", service.scaleTotal(slip));
    }

    // ── 3. Dynamic Earnings Extraction Tests ──────────────────────────────────────

    @Test
    @DisplayName("buildEarnings: extracts all EARNING lines dynamically and formats scale to 2 decimals")
    void buildEarnings_ExtractsLinesDynamically_MatchingUiComponents() {
        List<EmpPayslipLine> lines = List.of(
                EmpPayslipLine.builder().variableName("Basic").lineType("EARNING").amount(new BigDecimal("1000.00")).build(),
                EmpPayslipLine.builder().variableName("HRA").lineType("EARNING").amount(new BigDecimal("500.00")).build(),
                EmpPayslipLine.builder().variableName("SI").lineType("EARNING").amount(new BigDecimal("350.50")).build(),
                EmpPayslipLine.builder().variableName("Attendance Incentive").lineType("EARNING").amount(new BigDecimal("149.50")).build(),
                EmpPayslipLine.builder().variableName("PF").lineType("DEDUCTION").amount(new BigDecimal("180.00")).build(),
                EmpPayslipLine.builder().variableName("Zero Earning").lineType("EARNING").amount(BigDecimal.ZERO).build()
        );
        slip.setLines(lines);

        List<PayslipReportData.Line> earnings = service.buildEarnings(slip);

        assertEquals(4, earnings.size(), "Should only include positive EARNING lines");

        // Line 1: Basic Salary (1000 / 20 = 50.00)
        assertEquals("Basic", earnings.get(0).getParticulars());
        assertEquals("50.00", earnings.get(0).getScale());
        assertEquals("1000.0", earnings.get(0).getAmount());

        // Line 2: House Rent Allowance (500 / 20 = 25.00)
        assertEquals("HRA", earnings.get(1).getParticulars());
        assertEquals("25.00", earnings.get(1).getScale());
        assertEquals("500.0", earnings.get(1).getAmount());

        // Line 3: Special Allowance (350.50 / 20 = 17.53)
        assertEquals("SI", earnings.get(2).getParticulars());
        assertEquals("17.53", earnings.get(2).getScale());
        assertEquals("350.5", earnings.get(2).getAmount());

        // Line 4: Attendance Incentive has no scale
        assertEquals("Attendance Incentive", earnings.get(3).getParticulars());
        assertEquals("", earnings.get(3).getScale());
        assertEquals("149.5", earnings.get(3).getAmount());
    }

    // ── 4. Deductions Extraction Tests ───────────────────────────────────────────

    @Test
    @DisplayName("buildDeductions: prioritizes statutory ESI and PF before other deductions")
    void buildDeductions_PrioritizesStatutoryBeforeCustomDeductions() {
        slip.setPfEmployee(new BigDecimal("1800.00"));
        slip.setEsiEmployee(new BigDecimal("250.00"));

        List<EmpPayslipLine> lines = List.of(
                EmpPayslipLine.builder().variableName("Food Deduction").lineType("DEDUCTION").amount(new BigDecimal("500.00")).build(),
                EmpPayslipLine.builder().variableName("Travel Deduction").lineType("DEDUCTION").amount(new BigDecimal("300.00")).build(),
                EmpPayslipLine.builder().variableName("PF").lineType("DEDUCTION").amount(new BigDecimal("1800.00")).build(), // duplicated in lines
                EmpPayslipLine.builder().variableName("Basic").lineType("EARNING").amount(new BigDecimal("10000.00")).build()
        );
        slip.setLines(lines);

        List<PayslipReportData.Line> deductions = service.buildDeductions(slip);

        assertEquals(4, deductions.size(), "Should have ESI, PF, and 2 custom deductions (no duplicate PF)");

        assertEquals("ESI", deductions.get(0).getParticulars());
        assertEquals("", deductions.get(0).getScale());
        assertEquals("250.0", deductions.get(0).getAmount());

        assertEquals("PF", deductions.get(1).getParticulars());
        assertEquals("", deductions.get(1).getScale());
        assertEquals("1800.0", deductions.get(1).getAmount());

        assertEquals("Food Deduction", deductions.get(2).getParticulars());
        assertEquals("", deductions.get(2).getScale());
        assertEquals("500.0", deductions.get(2).getAmount());

        assertEquals("Travel Deduction", deductions.get(3).getParticulars());
        assertEquals("", deductions.get(3).getScale());
        assertEquals("300.0", deductions.get(3).getAmount());
    }

    // ── 5. Full Data Assembly (buildData) Tests ───────────────────────────────────

    @Test
    @DisplayName("buildData: populates employee info, totals and net pay in words")
    void buildData_PopulatesAllFieldsProperly() {
        when(empMasterRepository.findByEmpNoWithJobDetail("10063")).thenReturn(Optional.of(employee));
        when(companyRepository.findAll()).thenReturn(List.of(company));
        // PF / UAN / ESI numbers now come from the benefit row, not from EmpMaster.
        when(benefitDetailRepository.findByEmployee_EmpNo("10063")).thenReturn(Optional.of(
                com.jeevantech.payroll.entity.employee.EmpBenefitDetail.builder()
                        .pfNo("PF/1").uanNo("UAN1").esiNo("ESI1").build()));

        slip.setLines(List.of(
                EmpPayslipLine.builder().variableName("Basic").lineType("EARNING").amount(new BigDecimal("2000.00")).build()
        ));

        PayslipReportData data = service.buildData(slip);
        assertEquals("PF/1", data.getPfNo());
        assertEquals("UAN1", data.getUanNo());
        assertEquals("ESI1", data.getEsiNo());

        assertNotNull(data);
        assertEquals("Jeevan Technologies", data.getCompanyName());
        assertEquals("10063", data.getEmployeeCode());
        assertEquals("John Doe", data.getEmployeeName());
        assertEquals("Senior Technician", data.getDesignation());
        assertEquals("August-2026", data.getPayMonthLabel());
        assertEquals("20", data.getPresentDays());
        assertEquals("1", data.getNationalHolidayDays());

        // Totals formatting
        assertEquals("100.00", data.getTotalScale()); // Basic 2000 / 20 days
        assertEquals("3000", data.getTotalEarnings());
        assertEquals("500", data.getTotalDeductions());
        assertEquals("2500", data.getNetPay());
        assertTrue(data.getNetPayInWords().startsWith("Rupees"), "Net pay in words must start with 'Rupees'");
        assertTrue(data.getNetPayInWords().endsWith("Only"), "Net pay in words must end with 'Only'");
    }

    // ── 6. PDF Rendering Orchestration Tests ─────────────────────────────────────

    @Test
    @DisplayName("renderPayslipPdfById: fetches slip, executes template engine and renderer")
    void renderPayslipPdfById_RendersSuccessfully() {
        when(payslipRepository.findById(101L)).thenReturn(Optional.of(slip));
        when(empMasterRepository.findByEmpNoWithJobDetail("10063")).thenReturn(Optional.of(employee));
        when(companyRepository.findAll()).thenReturn(List.of(company));
        when(templateEngine.process(eq("reports/payslip"), any(Context.class))).thenReturn("<html>Payslip</html>");
        when(reportRenderer.renderToPdf(eq("<html>Payslip</html>"), anyList())).thenReturn(new byte[]{1, 2, 3});

        byte[] result = service.renderPayslipPdfById(101L);

        assertNotNull(result);
        assertArrayEquals(new byte[]{1, 2, 3}, result);

        ArgumentCaptor<Context> contextCaptor = ArgumentCaptor.forClass(Context.class);
        verify(templateEngine).process(eq("reports/payslip"), contextCaptor.capture());

        PayslipReportData capturedData = (PayslipReportData) contextCaptor.getValue().getVariable("p");
        assertNotNull(capturedData);
        assertEquals("10063", capturedData.getEmployeeCode());
        assertEquals("", capturedData.getTotalScale(), "No salary components, so no scale total");
    }

    @Test
    @DisplayName("renderPayslipPdfById: throws ResourceNotFoundException when payslip ID does not exist")
    void renderPayslipPdfById_ThrowsException_WhenNotFound() {
        when(payslipRepository.findById(999L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.renderPayslipPdfById(999L));
    }

    @Test
    @DisplayName("renderPayslipPdf: throws ResourceNotFoundException when active slip for empNo and month is absent")
    void renderPayslipPdf_ThrowsException_WhenActiveSlipNotFound() {
        when(payslipRepository.findActiveByPayMonth("2026-08")).thenReturn(List.of());

        assertThrows(ResourceNotFoundException.class, () -> service.renderPayslipPdf("10063", "2026-08"));
    }

    // ── 7. Utility Tests ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("filenameFor: formats the suggested file download name")
    void filenameFor_FormatsCorrectly() {
        assertEquals("Wage-Slip_10063_2026-08.pdf", service.filenameFor("10063", "2026-08"));
    }
}
