package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.employee.EmpBenefitDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable;
import com.jeevantech.payroll.entity.master.MasterFoodDeduction;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.entity.master.MasterSalaryCalculationSetting;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.entity.salary.PayrollRunEntry;
import com.jeevantech.payroll.entity.salary.PayrollRunEntryLine;
import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import com.jeevantech.payroll.repository.employee.EmpBenefitDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpExitDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpTravelDeductionAssignmentRepository;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterFoodDeductionRepository;
import com.jeevantech.payroll.repository.master.MasterAttendanceRewardRepository;
import com.jeevantech.payroll.repository.master.MasterRateMultiplierRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCalculationSettingRepository;
import com.jeevantech.payroll.repository.salary.EmpAllowanceDeductionRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendMonthlySummaryRepository;
import com.jeevantech.payroll.service.attendance.MonthlyAttendanceConsolidationService;
import com.jeevantech.payroll.service.salary.SalaryCalculationService.SalaryCalculationContext;
import com.jeevantech.payroll.service.salary.engine.BenefitNormsResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Salary food and mess fee deduction unit tests")
class SalaryFoodDeductionTest {

    @Mock private EmpMasterRepository empMasterRepository;
    @Mock private EmpAttendDailySummaryRepository attendDailySummaryRepository;
    @Mock private EmpSalaryAssignmentRepository salaryAssignmentRepository;
    @Mock private EmpAllowanceDeductionRepository allowanceDeductionRepository;
    @Mock private EmpExitDetailRepository exitDetailRepository;
    @Mock private EmpBenefitDetailRepository benefitDetailRepository;
    @Mock private EmpTravelDeductionAssignmentRepository travelDeductionAssignmentRepository;
    @Mock private MasterSalaryCalculationSettingRepository calcSettingRepository;
    @Mock private MasterRateMultiplierRepository rateMultiplierRepository;
    @Mock private MasterFoodDeductionRepository foodDeductionRepository;
    @Mock private MasterAttendanceRewardRepository attendanceRewardRepository;
    @Mock private MasterCommonLookupRepository lookupRepository;
    @Mock private BenefitNormsResolver benefitNormsResolver;
    @Mock private EmpAttendMonthlySummaryRepository monthlySummaryRepository;
    @Mock private MonthlyAttendanceConsolidationService consolidationService;

    @InjectMocks
    private SalaryCalculationService salaryCalculationService;

    private static final String EMP_NO = "EMP1001";
    private static final YearMonth PAY_MONTH = YearMonth.of(2026, 8); // 31 days
    private static final Integer CATEGORY_ID = 1;
    private static final BigDecimal FOOD_RATE_PER_DAY = new BigDecimal("50.00");

    private EmpMaster emp;
    private SalaryCalculationContext ctx;

    @BeforeEach
    void setUp() {
        emp = new EmpMaster();
        emp.setEmpNo(EMP_NO);

        ctx = new SalaryCalculationContext();

        // 1. Category and calculation settings
        MasterSalaryCategory category = new MasterSalaryCategory();
        category.setId(CATEGORY_ID);
        category.setCategoryName("Staff");

        MasterSalaryCalculationSetting setting = new MasterSalaryCalculationSetting();
        setting.setSalaryType("Monthly");
        setting.setCalculationType("Actual Month Days");
        ctx.calcSettingByCategory.put(CATEGORY_ID, setting);

        // 2. Contracted salary components (Basic = 20,000)
        MasterVariable basicVar = new MasterVariable();
        basicVar.setId(1);
        basicVar.setVariableName("BASIC");
        basicVar.setType(0); // 0 = EARNING
        basicVar.setPf(false);
        basicVar.setEsi(false);

        SalaryAssignmentVariable assignmentVar = new SalaryAssignmentVariable();
        assignmentVar.setVariable(basicVar);
        assignmentVar.setCalculatedAmount(new BigDecimal("20000.00"));

        EmpSalaryAssignment assignment = new EmpSalaryAssignment();
        assignment.setSalaryCategory(category);
        assignment.setBasicSalary(new BigDecimal("20000.00"));
        assignment.setVariables(List.of(assignmentVar));
        ctx.activeAssignmentByEmp.put(EMP_NO, assignment);

        // 3. Benefit detail (statutory flags)
        EmpBenefitDetail benefit = new EmpBenefitDetail();
        benefit.setIsPf(false);
        benefit.setIsEsi(false);
        ctx.benefitDetailByEmp.put(EMP_NO, benefit);

        // 4. Food deduction master: deductOnPresent = 1, deductOnAbsent = 0, rate = 50/day
        MasterFoodDeduction foodDeduction = new MasterFoodDeduction();
        foodDeduction.setSalaryCategory(category);
        foodDeduction.setDeductOnPresent(1);
        foodDeduction.setDeductOnAbsent(0);
        foodDeduction.setDeductionAmountPerDay(FOOD_RATE_PER_DAY);
        ctx.foodDeductionsByCategoryId.put(CATEGORY_ID, List.of(foodDeduction));
    }

    @Test
    @DisplayName("Food deduction charges for (Present + On Duty + Holiday Worked) * Food Deduction Master Amount per Day")
    void testFoodDeductionChargesForPresentOnDutyAndHolidayWorkedDays() {
        // Attendance: 22 present days (20 plain + 2 on duty — presentDays already includes on-duty,
        // as the consolidation service stores it), 1 holiday worked day, 1 holiday, 4 week offs
        // Calendar days = 31, residual absent = 3
        EmpAttendMonthlySummary attendance = EmpAttendMonthlySummary.builder()
                .presentDays(new BigDecimal("22.00"))
                .onDutyDays(new BigDecimal("2.00"))
                .holidayWorkedDays(1)
                .holidayDays(1)
                .weekOffDays(4)
                .leaveDays(BigDecimal.ZERO)
                .build();
        ctx.monthlyAttendanceByEmp.put(EMP_NO, attendance);

        PayrollRunEntry entry = salaryCalculationService.computeForEmployee(
                emp, PAY_MONTH.toString(), PAY_MONTH, null, ctx);

        assertNotNull(entry, "Payroll entry should be generated");

        Optional<PayrollRunEntryLine> foodLine = entry.getLines().stream()
                .filter(l -> "Food Deduction".equals(l.getVariableName()))
                .findFirst();

        assertTrue(foodLine.isPresent(), "Food Deduction line must be present");

        // Formula: (Present + On Duty + Holiday Worked) * Food Deduction Master Amount per Day
        // Expected: (20 + 2 + 1) = 23 days * 50.00 = 1150.00
        BigDecimal expectedDeduction = new BigDecimal("23.00").multiply(FOOD_RATE_PER_DAY);
        assertEquals(0, expectedDeduction.compareTo(foodLine.get().getAmount()),
                "Food deduction must be based on (Present + On Duty + Holiday Worked) * rate (23 * 50 = 1150.00)");
    }

    @Test
    @DisplayName("Food deduction correctly includes holiday worked days in addition to present days")
    void testFoodDeductionIncludesHolidayWorkedDays() {
        // Employee A: 20 present days, 0 holiday worked days -> 20 * 50 = 1000.00
        EmpAttendMonthlySummary attendanceA = EmpAttendMonthlySummary.builder()
                .presentDays(new BigDecimal("20.00"))
                .holidayWorkedDays(0)
                .holidayDays(1)
                .weekOffDays(4)
                .leaveDays(BigDecimal.ZERO)
                .build();
        ctx.monthlyAttendanceByEmp.put(EMP_NO, attendanceA);

        PayrollRunEntry entryA = salaryCalculationService.computeForEmployee(
                emp, PAY_MONTH.toString(), PAY_MONTH, null, ctx);

        assertNotNull(entryA);
        BigDecimal foodDeductionA = entryA.getLines().stream()
                .filter(l -> "Food Deduction".equals(l.getVariableName()))
                .map(PayrollRunEntryLine::getAmount)
                .findFirst()
                .orElse(BigDecimal.ZERO);

        // Employee B: Same 20 present days, but worked on 2 holidays (holidayWorkedDays = 2) -> (20 + 2) * 50 = 1100.00
        EmpAttendMonthlySummary attendanceB = EmpAttendMonthlySummary.builder()
                .presentDays(new BigDecimal("20.00"))
                .holidayWorkedDays(2)
                .holidayDays(1)
                .weekOffDays(4)
                .leaveDays(BigDecimal.ZERO)
                .build();
        ctx.monthlyAttendanceByEmp.put(EMP_NO, attendanceB);

        PayrollRunEntry entryB = salaryCalculationService.computeForEmployee(
                emp, PAY_MONTH.toString(), PAY_MONTH, null, ctx);

        assertNotNull(entryB);
        BigDecimal foodDeductionB = entryB.getLines().stream()
                .filter(l -> "Food Deduction".equals(l.getVariableName()))
                .map(PayrollRunEntryLine::getAmount)
                .findFirst()
                .orElse(BigDecimal.ZERO);

        assertEquals(0, new BigDecimal("1000.00").compareTo(foodDeductionA));
        assertEquals(0, new BigDecimal("1100.00").compareTo(foodDeductionB));
    }
}
