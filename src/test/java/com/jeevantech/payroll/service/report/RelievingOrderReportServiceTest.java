package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.RelievingOrderData;
import com.jeevantech.payroll.entity.employee.*;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.repository.employee.*;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RelievingOrderReportServiceTest {

    @Mock
    private EmpMasterRepository empMasterRepository;

    @Mock
    private EmpJobDetailRepository empJobDetailRepository;

    @Mock
    private EmpContactDetailRepository empContactDetailRepository;

    @Mock
    private EmpExitDetailRepository empExitDetailRepository;

    @Mock
    private EmpSalaryAssignmentRepository empSalaryAssignmentRepository;

    @Mock
    private MasterCompanyRepository masterCompanyRepository;

    @Mock
    private SpringTemplateEngine templateEngine;

    @Mock
    private ReportRenderer reportRenderer;

    @InjectMocks
    private RelievingOrderReportService relievingOrderReportService;

    private EmpMaster employee;
    private EmpJobDetail jobDetail;

    @BeforeEach
    void setUp() {
        employee = EmpMaster.builder()
                .empNo("10063")
                .firstName("MUBARAK")
                .lastName("B")
                .gender("Male")
                .status("INACTIVE")
                .build();

        MasterCommonLookup designationLookup = new MasterCommonLookup();
        designationLookup.setLookupValue("Packing Supervisor");

        MasterCommonLookup departmentLookup = new MasterCommonLookup();
        departmentLookup.setLookupValue("Packing");

        jobDetail = EmpJobDetail.builder()
                .employee(employee)
                .designation(designationLookup)
                .department(departmentLookup)
                .dateOfJoining(LocalDate.of(2013, 4, 1))
                .build();
    }

    @Test
    @DisplayName("Should build relieving order data with configured defaults and company name from master")
    void testBuildRelievingOrderData_Defaults() {
        when(empMasterRepository.findById("10063")).thenReturn(Optional.of(employee));
        when(empJobDetailRepository.findByEmployee_EmpNo("10063")).thenReturn(Optional.of(jobDetail));
        when(empExitDetailRepository.findByEmployeeEmpNoOrderByIdDesc("10063")).thenReturn(Collections.emptyList());
        when(masterCompanyRepository.findByIsActiveTrue()).thenReturn(List.of(
                MasterCompany.builder().companyName("Ashok Textile Mills (P) Ltd").build()
        ));
        when(empSalaryAssignmentRepository.findFirstByEmployee_EmpNoAndEffectiveToIsNull("10063"))
                .thenReturn(Optional.of(EmpSalaryAssignment.builder()
                        .basicSalary(new BigDecimal("17500.00"))
                        .build()));
        when(empContactDetailRepository.findFirstByEmployee_EmpNoOrderByIsPrimaryDesc("10063"))
                .thenReturn(Optional.empty());

        RelievingOrderData data = relievingOrderReportService.buildRelievingOrderData("10063", null, null);

        assertNotNull(data);
        assertEquals("10063", data.getEmpNo());
        assertEquals("MUBARAK B", data.getEmployeeName());
        assertEquals("Mr.", data.getEmployeePrefix());
        assertEquals("Packing Supervisor", data.getDesignation());
        assertEquals("Ashok Textile Mills (P) Ltd", data.getCompanyName());
        assertEquals("25-07-2023", data.getResignationDate());
        assertEquals("31-07-2023", data.getWorkingDate());
        assertEquals("01-04-2013", data.getDateOfJoining());
        assertEquals("17500", data.getSalary());
        assertEquals("Authorized Signatory", data.getSignatoryTitle());
        assertEquals("He", data.getPronounSubject());
        assertEquals("his", data.getPronounPossessive());
    }

    @Test
    @DisplayName("Should set Business Hours, Top Date, and Company To Date to Resignation Date when resignation date is in the past")
    void testBuildRelievingOrderData_PastResignationDate_ExitDetail() {
        when(empMasterRepository.findById("10063")).thenReturn(Optional.of(employee));
        when(empJobDetailRepository.findByEmployee_EmpNo("10063")).thenReturn(Optional.of(jobDetail));

        EmpExitDetail exit = EmpExitDetail.builder()
                .lastWorkingDay(LocalDate.of(2026, 8, 31))
                .status("APPROVED")
                .build();
        exit.setCreatedDateTime(LocalDateTime.of(2026, 9, 18, 22, 46, 35));

        when(empExitDetailRepository.findByEmployeeEmpNoOrderByIdDesc("10063")).thenReturn(List.of(exit));
        when(masterCompanyRepository.findByIsActiveTrue()).thenReturn(List.of(
                MasterCompany.builder().companyName("Ashok Textile Mills (P) Ltd").build()
        ));
        when(empSalaryAssignmentRepository.findFirstByEmployee_EmpNoAndEffectiveToIsNull("10063"))
                .thenReturn(Optional.empty());
        when(empContactDetailRepository.findFirstByEmployee_EmpNoOrderByIsPrimaryDesc("10063"))
                .thenReturn(Optional.empty());

        RelievingOrderData data = relievingOrderReportService.buildRelievingOrderData("10063", null, null);

        assertNotNull(data);
        assertEquals("18-09-2026", data.getResignationDate());
        assertEquals("18-09-2026", data.getRelievingLetterDate()); // Top Date
        assertEquals("18-09-2026", data.getWorkingDate()); // Business Hours
        assertEquals("18-09-2026", data.getDateOfRelieving()); // Company To Date
        assertEquals("September-26", data.getLastMonth());
    }

    @Test
    @DisplayName("Should set all date fields to custom apply date when custom resignation date is in the past")
    void testBuildRelievingOrderData_CustomPastApplyDate() {
        when(empMasterRepository.findById("10063")).thenReturn(Optional.of(employee));
        when(empJobDetailRepository.findByEmployee_EmpNo("10063")).thenReturn(Optional.of(jobDetail));
        when(empExitDetailRepository.findByEmployeeEmpNoOrderByIdDesc("10063")).thenReturn(Collections.emptyList());
        when(masterCompanyRepository.findByIsActiveTrue()).thenReturn(List.of(
                MasterCompany.builder().companyName("Ashok Textile Mills (P) Ltd").build()
        ));
        when(empSalaryAssignmentRepository.findFirstByEmployee_EmpNoAndEffectiveToIsNull("10063"))
                .thenReturn(Optional.empty());
        when(empContactDetailRepository.findFirstByEmployee_EmpNoOrderByIsPrimaryDesc("10063"))
                .thenReturn(Optional.empty());

        LocalDate pastResignationDate = LocalDate.of(2025, 3, 15);
        RelievingOrderData data = relievingOrderReportService.buildRelievingOrderData("10063", pastResignationDate, null);

        assertNotNull(data);
        assertEquals("15-03-2025", data.getResignationDate());
        assertEquals("15-03-2025", data.getRelievingLetterDate());
        assertEquals("15-03-2025", data.getWorkingDate());
        assertEquals("15-03-2025", data.getDateOfRelieving());
        assertEquals("March-25", data.getLastMonth());
    }

    @Test
    @DisplayName("Should render PDF with PDFBox fallback when Gotenberg fails")
    void testRenderRelievingOrderPdf_Fallback() {
        when(empMasterRepository.findById("10063")).thenReturn(Optional.of(employee));
        when(empJobDetailRepository.findByEmployee_EmpNo("10063")).thenReturn(Optional.of(jobDetail));
        when(empExitDetailRepository.findByEmployeeEmpNoOrderByIdDesc("10063")).thenReturn(Collections.emptyList());
        when(masterCompanyRepository.findByIsActiveTrue()).thenReturn(List.of(
                MasterCompany.builder().companyName("Ashok Textile Mills (P) Ltd").build()
        ));
        when(empSalaryAssignmentRepository.findFirstByEmployee_EmpNoAndEffectiveToIsNull("10063"))
                .thenReturn(Optional.empty());
        when(empContactDetailRepository.findFirstByEmployee_EmpNoOrderByIsPrimaryDesc("10063"))
                .thenReturn(Optional.empty());

        when(templateEngine.process(eq("reports/relieving-order"), any())).thenReturn("<html>dummy</html>");
        when(reportRenderer.renderToPdf(any(), any())).thenThrow(new RuntimeException("Gotenberg offline"));

        byte[] pdf = relievingOrderReportService.renderRelievingOrderPdf("10063", null, null);

        assertNotNull(pdf);
        assertTrue(pdf.length > 100);
        // PDF magic header %PDF-
        assertEquals('%', (char) pdf[0]);
        assertEquals('P', (char) pdf[1]);
        assertEquals('D', (char) pdf[2]);
        assertEquals('F', (char) pdf[3]);
    }
}
