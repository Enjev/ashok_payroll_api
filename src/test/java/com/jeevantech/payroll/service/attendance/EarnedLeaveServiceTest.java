package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.leave.EarnedLeavePayoutRequest;
import com.jeevantech.payroll.dto.response.leave.EarnedLeaveHistoryResponse;
import com.jeevantech.payroll.dto.response.leave.EarnedLeaveMonthDetailDTO;
import com.jeevantech.payroll.dto.response.leave.EarnedLeaveSummaryResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import com.jeevantech.payroll.entity.tams.EmpEarnedLeaveCalculation;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendMonthlySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpEarnedLeaveCalculationRepository;
import com.jeevantech.payroll.service.attendance.impl.EarnedLeaveServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EarnedLeaveServiceTest {

    @Mock
    private EmpEarnedLeaveCalculationRepository calculationRepository;

    @Mock
    private EmpAttendMonthlySummaryRepository monthlySummaryRepository;

    @Mock
    private EmpMasterRepository empMasterRepository;

    @Mock
    private EmpSalaryAssignmentRepository salaryAssignmentRepository;

    @Mock
    private EmpAttendDailySummaryRepository dailySummaryRepository;

    @InjectMocks
    private EarnedLeaveServiceImpl earnedLeaveService;

    private EmpMaster employee;
    private MasterBranch branch;
    private MasterSalaryCategory salaryCategory;
    private EmpEarnedLeaveCalculation elCalc;

    @BeforeEach
    void setUp() {
        branch = MasterBranch.builder()
                .branchId(1)
                .branchName("Spinning Unit")
                .build();

        salaryCategory = MasterSalaryCategory.builder()
                .id(10)
                .categoryName("Worker")
                .build();

        EmpJobDetail job = EmpJobDetail.builder()
                .branch(branch)
                .salaryCategory(salaryCategory)
                .build();

        employee = EmpMaster.builder()
                .empNo("EMP200")
                .firstName("Kumar")
                .jobDetail(job)
                .build();

        elCalc = EmpEarnedLeaveCalculation.builder()
                .id(1L)
                .employee(employee)
                .calculationYear(2025)
                .totalWorkingDays(new BigDecimal("260"))
                .elAvailableDays(new BigDecimal("13.00"))
                .elBalanceDays(new BigDecimal("13.00"))
                .salaryRate(new BigDecimal("500.00"))
                .elPaidAmount(BigDecimal.ZERO)
                .isPaid(false)
                .build();
                
        lenient().when(empMasterRepository.findById("EMP200")).thenReturn(Optional.of(employee));
    }

    @Test
    @DisplayName("getEarnedLeaveHistory should return 12-month details with eligible working days breakdown")
    void testGetEarnedLeaveHistory_WithMonthlySummaries() {
        when(calculationRepository.findByEmployee_EmpNoAndCalculationYear("EMP200", 2025))
                .thenReturn(Optional.of(elCalc));

        EmpAttendMonthlySummary janSummary = EmpAttendMonthlySummary.builder()
                .employee(employee)
                .summaryYear(2025)
                .summaryMonth(1)
                .presentDays(new BigDecimal("22.00"))
                .onDutyDays(new BigDecimal("2.00"))
                .holidayDays(2)
                .holidayWorkedDays(1)
                .halfDayCount(2)
                .absentDays(new BigDecimal("3.00"))
                .elDays(BigDecimal.ZERO)
                .totalWorkingDays(25)
                .build();

        when(monthlySummaryRepository.findByEmployee_EmpNoAndSummaryYearOrderBySummaryMonthAsc("EMP200", 2025))
                .thenReturn(List.of(janSummary));

        EarnedLeaveHistoryResponse history = earnedLeaveService.getEarnedLeaveHistory("EMP200", 2025);

        assertNotNull(history);
        assertNotNull(history.getSummary());
        assertEquals("EMP200", history.getSummary().getEmpNo());
        assertEquals(12, history.getMonthlyDetails().size());

        EarnedLeaveMonthDetailDTO jan = history.getMonthlyDetails().get(0);
        assertEquals(1, jan.getMonthNumber());
        assertEquals("JAN", jan.getMonthName());
        assertEquals(new BigDecimal("22.00"), jan.getPresentDays());
        assertEquals(new BigDecimal("2.00"), jan.getOnDutyDays());
        assertEquals(2, jan.getHolidayDays());
        assertEquals(1, jan.getHolidayWorkedDays());
        // present (22) >= onDuty(2) + halfDay(1), so eligible days (present + holidayWorked) = 22 + 1 = 23
        assertEquals(new BigDecimal("23.00"), jan.getEligibleWorkingDays());
        assertTrue(jan.getIsEligible()); // 25 >= 19 threshold
    }

    @Test
    @DisplayName("getEarnedLeaveHistory should fallback to daily summaries when monthly summaries are missing")
    void testGetEarnedLeaveHistory_DailyFallback() {
        when(calculationRepository.findByEmployee_EmpNoAndCalculationYear("EMP200", 2025))
                .thenReturn(Optional.of(elCalc));
        when(monthlySummaryRepository.findByEmployee_EmpNoAndSummaryYearOrderBySummaryMonthAsc("EMP200", 2025))
                .thenReturn(Collections.emptyList());

        List<EmpAttendDailySummary> dailyRows = List.of(
                EmpAttendDailySummary.builder().employee(employee).status("PRESENT").build(),
                EmpAttendDailySummary.builder().employee(employee).status("PRESENT").build(),
                EmpAttendDailySummary.builder().employee(employee).status("ON_DUTY").build(),
                EmpAttendDailySummary.builder().employee(employee).status("HOLIDAY").build()
        );
        when(dailySummaryRepository.findByEmployeeAndMonth("EMP200", 2025, 1)).thenReturn(dailyRows);

        EarnedLeaveHistoryResponse history = earnedLeaveService.getEarnedLeaveHistory("EMP200", 2025);

        assertNotNull(history);
        assertEquals(12, history.getMonthlyDetails().size());
        EarnedLeaveMonthDetailDTO jan = history.getMonthlyDetails().get(0);
        assertEquals(new BigDecimal("2"), jan.getPresentDays());
        assertEquals(new BigDecimal("1"), jan.getOnDutyDays());
        assertEquals(1, jan.getHolidayDays());
        assertEquals(new BigDecimal("3"), jan.getEligibleWorkingDays());
        assertFalse(jan.getIsEligible()); // 4 < 19 threshold
    }

    @Test
    @DisplayName("calculatePayout should set isPaid to true and calculate payout amount")
    void testCalculatePayout() {
        EarnedLeavePayoutRequest request = EarnedLeavePayoutRequest.builder()
                .calculationYear(2025)
                .empNos(List.of("EMP200"))
                .build();

        when(calculationRepository.findByCalculationYearAndEmployee_EmpNoIn(2025, List.of("EMP200")))
                .thenReturn(List.of(elCalc));
        when(calculationRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        List<EarnedLeaveSummaryResponse> resp = earnedLeaveService.calculatePayout(request);

        assertNotNull(resp);
        assertEquals(1, resp.size());
        assertTrue(elCalc.getIsPaid());
        assertNotNull(elCalc.getCalculationDate());
        assertEquals(new BigDecimal("6500.00"), elCalc.getElPaidAmount());
    }

    @Test
    @DisplayName("calculatePayout rejects an empty selection unless selectAll is explicit")
    void testCalculatePayoutRequiresSelection() {
        for (List<String> empty : Arrays.asList(null, List.<String>of())) {
            EarnedLeavePayoutRequest request = EarnedLeavePayoutRequest.builder()
                    .calculationYear(2025).empNos(empty).build();
            assertThrows(com.jeevantech.payroll.exception.ValidationException.class,
                    () -> earnedLeaveService.calculatePayout(request));
        }
        verify(calculationRepository, never()).findByCalculationYear(anyInt());
        verify(calculationRepository, never()).saveAll(anyList());
    }

    @Test
    @DisplayName("calculatePayout with selectAll=true still pays everyone for the year")
    void testCalculatePayoutSelectAll() {
        EarnedLeavePayoutRequest request = EarnedLeavePayoutRequest.builder()
                .calculationYear(2025).selectAll(true).build();
        when(calculationRepository.findByCalculationYear(2025)).thenReturn(List.of(elCalc));
        when(calculationRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        assertEquals(1, earnedLeaveService.calculatePayout(request).size());
        assertTrue(elCalc.getIsPaid());
    }

    @Test
    @DisplayName("resetPayout should reset isPaid to false and paid amount to 0")
    void testResetPayout() {
        elCalc.setIsPaid(true);
        elCalc.setElPaidAmount(new BigDecimal("6500.00"));

        EarnedLeavePayoutRequest request = EarnedLeavePayoutRequest.builder()
                .calculationYear(2025)
                .empNos(List.of("EMP200"))
                .build();

        when(calculationRepository.findByCalculationYearAndEmployee_EmpNoIn(2025, List.of("EMP200")))
                .thenReturn(List.of(elCalc));
        when(calculationRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        int resetCount = earnedLeaveService.resetPayout(request);

        assertEquals(1, resetCount);
        assertFalse(elCalc.getIsPaid());
        assertNull(elCalc.getCalculationDate());
        assertEquals(BigDecimal.ZERO, elCalc.getElPaidAmount());
    }
}
