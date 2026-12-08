package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.salary.overtime.OvertimeCalculationRequest;
import com.jeevantech.payroll.dto.salary.overtime.OvertimeDeleteRequest;
import com.jeevantech.payroll.dto.salary.overtime.OvertimePayoutRequest;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.entity.salary.EmpOvertimeCalculation;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.master.MasterRateMultiplierRepository;
import com.jeevantech.payroll.repository.salary.EmpOvertimeCalculationRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpOvertimeRepository;
import com.jeevantech.payroll.service.attendance.OvertimeEligibilityPolicy;
import com.jeevantech.payroll.service.process.PayrollPrerequisiteGuard;
import com.jeevantech.payroll.service.salary.impl.OvertimeCalculationServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A saved overtime payment is what the employee signs for: only Reset may change it. */
@ExtendWith(MockitoExtension.class)
class OvertimeSavedRecordLockTest {

    @Mock private EmpOvertimeCalculationRepository overtimeCalculationRepository;
    @Mock private EmpMasterRepository empMasterRepository;
    @Mock private MasterCompanyRepository companyRepository;
    @Mock private EmpSalaryAssignmentRepository salaryAssignmentRepository;
    @Mock private MasterRateMultiplierRepository rateMultiplierRepository;
    @Mock private EmpAttendDailySummaryRepository dailySummaryRepository;
    @Mock private EmpOvertimeRepository empOvertimeRepository;
    @Mock private OvertimeEligibilityPolicy overtimeEligibility;
    @Mock private PayrollPrerequisiteGuard prerequisiteGuard;

    @InjectMocks private OvertimeCalculationServiceImpl service;

    private final EmpMaster employee = EmpMaster.builder().empNo("E1").build();

    private EmpOvertimeCalculation savedAtDoubleRate() {
        return EmpOvertimeCalculation.builder()
                .id(1L)
                .employee(employee)
                .rateMultiplier("2X")
                .multiplierValue(new BigDecimal("2"))
                .hourlySalary(new BigDecimal("62.50"))
                .overtimeHours(new BigDecimal("4.00"))
                .overtimeAmount(new BigDecimal("500.00"))
                .paidAmount(new BigDecimal("500.00"))
                .status("SAVED")
                .isSaved(true)
                .calculationYear(2026)
                .calculationMonth(11)
                .build();
    }

    private OvertimePayoutRequest payout(String multiplier) {
        OvertimePayoutRequest request = new OvertimePayoutRequest();
        request.setCompanyId(1);
        request.setCalculationYear(2026);
        request.setCalculationMonth(11);
        request.setEmpNos(List.of("E1"));
        request.setRateMultiplier(multiplier);
        return request;
    }

    private void stored(EmpOvertimeCalculation record) {
        when(overtimeCalculationRepository.findDetailedByCompanyAndYearAndMonthAndEmpNos(1, 2026, 11, List.of("E1")))
                .thenReturn(List.of(record));
    }

    @Test
    void syncLeavesASavedPaymentAsItWas() {
        EmpOvertimeCalculation record = savedAtDoubleRate();
        when(companyRepository.findById(1)).thenReturn(Optional.of(new MasterCompany()));
        when(empMasterRepository.findActiveByCompanyIdForBonus(1)).thenReturn(List.of(employee));
        when(overtimeCalculationRepository.findByCompany_CompanyIdAndCalculationYearAndCalculationMonth(1, 2026, 11))
                .thenReturn(List.of(record));

        int synced = service.calculateOrSyncOvertime(OvertimeCalculationRequest.builder()
                .companyId(1).calculationYear(2026).calculationMonth(11).build());

        assertEquals(0, synced);
        assertEquals("2X", record.getRateMultiplier());
        assertEquals(new BigDecimal("500.00"), record.getOvertimeAmount());
        assertEquals(new BigDecimal("500.00"), record.getPaidAmount());
    }

    @Test
    void syncKeepsTheMultiplierAPaymentWasCalculatedAt() {
        EmpOvertimeCalculation record = savedAtDoubleRate();
        record.setIsSaved(false);
        record.setStatus("CALCULATED");
        when(companyRepository.findById(1)).thenReturn(Optional.of(new MasterCompany()));
        when(empMasterRepository.findActiveByCompanyIdForBonus(1)).thenReturn(List.of(employee));
        when(overtimeCalculationRepository.findByCompany_CompanyIdAndCalculationYearAndCalculationMonth(1, 2026, 11))
                .thenReturn(List.of(record));
        when(salaryAssignmentRepository.findActiveForPayroll(List.of("E1"), "ACTIVE")).thenReturn(List.of(
                EmpSalaryAssignment.builder().employee(employee).basicSalary(new BigDecimal("500")).build()));
        when(dailySummaryRepository.findByEmployeeInAndMonth(List.of("E1"), 2026, 11)).thenReturn(List.of(
                EmpAttendDailySummary.builder().employee(employee).overtimeMins(240).build()));
        when(overtimeEligibility.earnsOvertime(org.mockito.ArgumentMatchers.<com.jeevantech.payroll.entity.master.MasterSalaryCategory>any(), any(), any())).thenReturn(true);

        service.calculateOrSyncOvertime(OvertimeCalculationRequest.builder()
                .companyId(1).calculationYear(2026).calculationMonth(11).build());

        assertEquals("2X", record.getRateMultiplier());
        assertEquals(new BigDecimal("500.00"), record.getOvertimeAmount());
    }

    @Test
    void calculateDoesNotTouchASavedPayment() {
        EmpOvertimeCalculation record = savedAtDoubleRate();
        stored(record);

        service.calculateSelectedPayout(payout("1X"));

        assertEquals("SAVED", record.getStatus());
        assertEquals(new BigDecimal("500.00"), record.getOvertimeAmount());
    }

    @Test
    void resetUnlocksASavedPayment() {
        EmpOvertimeCalculation record = savedAtDoubleRate();
        stored(record);
        when(overtimeCalculationRepository.saveAll(anyList())).thenAnswer(i -> i.getArgument(0));

        service.resetPayout(payout(null));

        assertEquals(false, record.getIsSaved());
        assertEquals("PENDING", record.getStatus());
    }

    @Test
    void aSavedPaymentCannotBeDeleted() {
        EmpOvertimeCalculation record = savedAtDoubleRate();
        when(overtimeCalculationRepository.findById(1L)).thenReturn(Optional.of(record));

        assertThrows(ValidationException.class, () -> service.deleteOvertimeCalculation(1L));

        verify(overtimeCalculationRepository, never()).delete(record);
    }

    @Test
    void aBatchHoldingASavedPaymentIsNotDeleted() {
        when(overtimeCalculationRepository.findAllById(List.of(1L))).thenReturn(List.of(savedAtDoubleRate()));
        OvertimeDeleteRequest request = new OvertimeDeleteRequest();
        request.setIds(List.of(1L));

        assertThrows(ValidationException.class, () -> service.deleteOvertimeCalculationsBatch(request));

        verify(overtimeCalculationRepository, never()).deleteAll(anyList());
    }
}
