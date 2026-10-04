package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.request.salary.SettlementSaveRequest;
import com.jeevantech.payroll.dto.response.salary.SettlementPreviewResponse;
import com.jeevantech.payroll.entity.employee.EmpExitDetail;
import com.jeevantech.payroll.entity.employee.EmpExitSettlement;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.salary.PayrollRunEntry;
import com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpExitDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpExitSettlementRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.tams.EmpLeaveBalanceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SettlementEngineServiceTest {

    @Mock
    private EmpExitDetailRepository exitDetailRepository;
    @Mock
    private EmpExitSettlementRepository exitSettlementRepository;
    @Mock
    private EmpSalaryAssignmentRepository salaryAssignmentRepository;
    @Mock
    private EmpLeaveBalanceRepository leaveBalanceRepository;
    @Mock
    private SalaryCalculationService salaryCalculationService;

    @InjectMocks
    private SettlementEngineService settlementEngineService;

    private EmpMaster employee;
    private EmpJobDetail jobDetail;
    private EmpExitDetail exitDetail;

    @BeforeEach
    void setUp() {
        employee = new EmpMaster();
        employee.setEmpNo("EMP001");
        employee.setFirstName("John");
        employee.setLastName("Doe");

        jobDetail = new EmpJobDetail();
        jobDetail.setDateOfJoining(LocalDate.of(2018, 1, 1));
        employee.setJobDetail(jobDetail);

        exitDetail = new EmpExitDetail();
        exitDetail.setId(100);
        exitDetail.setEmployee(employee);
        exitDetail.setLastWorkingDay(LocalDate.of(2024, 7, 31)); // 6 years, 6 months, 30 days -> rounds up to 7 gratuity years
    }

    @Test
    @DisplayName("previewSettlement throws ResourceNotFoundException when exit detail is missing")
    void previewSettlement_missingExitDetail_throwsResourceNotFound() {
        when(exitDetailRepository.findById(999)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () ->
                settlementEngineService.previewSettlement("EMP001", 999));
    }

    @Test
    @DisplayName("previewSettlement throws AccessDeniedException when exit detail belongs to another employee")
    void previewSettlement_mismatchedEmployee_throwsAccessDenied() {
        when(exitDetailRepository.findById(100)).thenReturn(Optional.of(exitDetail));

        assertThrows(AccessDeniedException.class, () ->
                settlementEngineService.previewSettlement("OTHER_EMP", 100));
    }

    @Test
    @DisplayName("saveSettlement throws ValidationException when settlement is already APPROVED")
    void saveSettlement_alreadyApproved_throwsValidationException() {
        when(exitDetailRepository.findById(100)).thenReturn(Optional.of(exitDetail));

        EmpExitSettlement approvedSettlement = new EmpExitSettlement();
        approvedSettlement.setStatus("APPROVED");
        when(exitSettlementRepository.findByEmployee_EmpNoAndExitDetail_Id("EMP001", 100))
                .thenReturn(Optional.of(approvedSettlement));

        SettlementSaveRequest request = new SettlementSaveRequest();
        request.setNoticePeriodRequiredDays(30);
        request.setNoticePeriodServedDays(30);

        assertThrows(ValidationException.class, () ->
                settlementEngineService.saveSettlement("EMP001", 100, request, "admin"));
    }

    @Test
    @DisplayName("H-6 Regression Guard: previewSettlement and saveSettlement produce identical amounts")
    void previewAndSave_produceIdenticalAmounts() {
        when(exitDetailRepository.findById(100)).thenReturn(Optional.of(exitDetail));

        // Setup active salary assignment with Basic (marked for Gratuity)
        MasterVariable basicVar = new MasterVariable();
        basicVar.setVariableName("Basic");
        basicVar.setType(0); // Earning
        basicVar.setGratuity(true);
        basicVar.setEl(false);

        SalaryAssignmentVariable sav = new SalaryAssignmentVariable();
        sav.setVariable(basicVar);
        sav.setCalculatedAmount(new BigDecimal("26000"));

        EmpSalaryAssignment assignment = new EmpSalaryAssignment();
        assignment.setVariables(List.of(sav));
        when(salaryAssignmentRepository.findActiveForPayroll(List.of("EMP001"), "ACTIVE"))
                .thenReturn(List.of(assignment));

        when(leaveBalanceRepository.findByEmployeeAndYearWithLeaveType(eq("EMP001"), any()))
                .thenReturn(Collections.emptyList());

        PayrollRunEntry payrollEntry = new PayrollRunEntry();
        payrollEntry.setNetPay(new BigDecimal("25000"));
        when(salaryCalculationService.buildContext(any(), any(), any(), eq(false)))
                .thenReturn(mock(SalaryCalculationService.SalaryCalculationContext.class));
        when(salaryCalculationService.computeForEmployee(any(), any(), any(), any(), any()))
                .thenReturn(payrollEntry);

        when(exitSettlementRepository.findByEmployee_EmpNoAndExitDetail_Id("EMP001", 100))
                .thenReturn(Optional.empty());

        // 1. Run Preview
        SettlementPreviewResponse preview = settlementEngineService.previewSettlement("EMP001", 100);

        // Gratuity: 6 years, 6 months -> (26000 * 15 * 6) / 26 = 90,000
        assertEquals(new BigDecimal("90000"), preview.getGratuityAmount());
        assertEquals(new BigDecimal("25000"), preview.getFinalMonthSalary());
        assertEquals(BigDecimal.ZERO, preview.getLeaveEncashmentAmount());

        // 2. Run Save
        SettlementSaveRequest saveRequest = new SettlementSaveRequest();
        saveRequest.setNoticePeriodRequiredDays(30);
        saveRequest.setNoticePeriodServedDays(30);
        saveRequest.setNoticePeriodPayout(BigDecimal.ZERO);
        saveRequest.setNoticePeriodRecovery(BigDecimal.ZERO);
        saveRequest.setAssetRecovery(BigDecimal.ZERO);
        saveRequest.setOtherEarnings(BigDecimal.ZERO);
        saveRequest.setOtherDeductions(BigDecimal.ZERO);
        saveRequest.setRemarks("F&F settlement test");

        settlementEngineService.saveSettlement("EMP001", 100, saveRequest, "hr_manager");

        ArgumentCaptor<EmpExitSettlement> captor = ArgumentCaptor.forClass(EmpExitSettlement.class);
        verify(exitSettlementRepository).save(captor.capture());
        EmpExitSettlement saved = captor.getValue();

        // Regression Guard: Assert identical derived figures
        assertEquals(preview.getGratuityAmount(), saved.getGratuityAmount());
        assertEquals(preview.getFinalMonthSalary(), saved.getFinalMonthSalary());
        assertEquals(preview.getLeaveEncashmentAmount(), saved.getLeaveEncashmentAmount());
        assertEquals(new BigDecimal("115000"), saved.getNetSettlementAmount()); // 90000 + 25000
        assertEquals(30, saved.getNoticePeriodRequiredDays());
        assertEquals(30, saved.getNoticePeriodServedDays());
        assertEquals("PENDING_APPROVAL", saved.getStatus());
    }

    @Test
    @DisplayName("Gratuity Calculation: 4y 11m is ineligible (< 5 years)")
    void gratuity_underFiveYears_returnsZero() {
        jobDetail.setDateOfJoining(LocalDate.of(2020, 1, 1));
        exitDetail.setLastWorkingDay(LocalDate.of(2024, 11, 30)); // 4 years 10 months 29 days

        when(exitDetailRepository.findById(100)).thenReturn(Optional.of(exitDetail));
        when(salaryAssignmentRepository.findActiveForPayroll(List.of("EMP001"), "ACTIVE"))
                .thenReturn(Collections.emptyList());

        SettlementPreviewResponse preview = settlementEngineService.previewSettlement("EMP001", 100);
        assertEquals(BigDecimal.ZERO, preview.getGratuityAmount());
    }

    @Test
    @DisplayName("Gratuity Calculation: 4y 7m is ineligible — the s.4(2) round-up must not create eligibility")
    void gratuity_fourYearsSevenMonths_isNotMadeEligibleByRoundUp() {
        // s.4(2) rounds a part-year of more than six months up to a full year when computing the
        // AMOUNT. s.4(1) eligibility is a separate test on COMPLETED years of continuous service.
        // Applying the round-up to eligibility would pay this employee for five years.
        jobDetail.setDateOfJoining(LocalDate.of(2020, 1, 1));
        exitDetail.setLastWorkingDay(LocalDate.of(2024, 8, 15)); // 4 years, 7 months, 14 days

        when(exitDetailRepository.findById(100)).thenReturn(Optional.of(exitDetail));
        when(salaryAssignmentRepository.findActiveForPayroll(List.of("EMP001"), "ACTIVE"))
                .thenReturn(Collections.emptyList());

        SettlementPreviewResponse preview = settlementEngineService.previewSettlement("EMP001", 100);

        assertEquals(BigDecimal.ZERO, preview.getGratuityAmount(),
                "4y7m has only 4 completed years — not eligible for gratuity");
        assertEquals(4, preview.getTenureYears());
        assertEquals(7, preview.getTenureMonths());
    }

    @Test
    @DisplayName("Gratuity Calculation: 5y 7m rounds up to 6 gratuity years")
    void gratuity_fiveYearsSevenMonths_roundsUpToSixYears() {
        jobDetail.setDateOfJoining(LocalDate.of(2018, 1, 1));
        exitDetail.setLastWorkingDay(LocalDate.of(2023, 8, 15)); // 5 years 7 months 14 days

        when(exitDetailRepository.findById(100)).thenReturn(Optional.of(exitDetail));

        MasterVariable basicVar = new MasterVariable();
        basicVar.setVariableName("Basic");
        basicVar.setType(0);
        basicVar.setGratuity(true);

        SalaryAssignmentVariable sav = new SalaryAssignmentVariable();
        sav.setVariable(basicVar);
        sav.setCalculatedAmount(new BigDecimal("26000"));

        EmpSalaryAssignment assignment = new EmpSalaryAssignment();
        assignment.setVariables(List.of(sav));
        when(salaryAssignmentRepository.findActiveForPayroll(List.of("EMP001"), "ACTIVE"))
                .thenReturn(List.of(assignment));

        SettlementPreviewResponse preview = settlementEngineService.previewSettlement("EMP001", 100);
        // (26000 * 15 * 6) / 26 = 90,000
        assertEquals(new BigDecimal("90000"), preview.getGratuityAmount());
    }

    @Test
    @DisplayName("Gratuity Calculation: Cap at ₹20,00,000 statutory limit")
    void gratuity_exceedingCap_isCappedAt20Lakhs() {
        jobDetail.setDateOfJoining(LocalDate.of(2000, 1, 1));
        exitDetail.setLastWorkingDay(LocalDate.of(2025, 1, 1)); // 25 years

        when(exitDetailRepository.findById(100)).thenReturn(Optional.of(exitDetail));

        MasterVariable basicVar = new MasterVariable();
        basicVar.setVariableName("Basic");
        basicVar.setType(0);
        basicVar.setGratuity(true);

        SalaryAssignmentVariable sav = new SalaryAssignmentVariable();
        sav.setVariable(basicVar);
        sav.setCalculatedAmount(new BigDecimal("260000")); // High base: 2,60,000 * 15 * 25 / 26 = 37,50,000 -> capped at 20,00,000

        EmpSalaryAssignment assignment = new EmpSalaryAssignment();
        assignment.setVariables(List.of(sav));
        when(salaryAssignmentRepository.findActiveForPayroll(List.of("EMP001"), "ACTIVE"))
                .thenReturn(List.of(assignment));

        SettlementPreviewResponse preview = settlementEngineService.previewSettlement("EMP001", 100);
        assertEquals(new BigDecimal("2000000"), preview.getGratuityAmount());
    }
}
