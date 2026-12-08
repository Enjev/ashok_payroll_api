package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.employee.EmpBenefitDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.employee.EmpTravelDeductionAssignment;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.entity.master.MasterSalaryCalculationSetting;
import com.jeevantech.payroll.entity.master.MasterTravelDeduction;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.entity.salary.EmpAllowanceDeduction;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.salary.PayrollRunEntry;
import com.jeevantech.payroll.entity.salary.PayrollRunEntryLine;
import com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import com.jeevantech.payroll.repository.employee.EmpBenefitDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpExitDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpTravelDeductionAssignmentRepository;
import com.jeevantech.payroll.repository.master.MasterAttendanceRewardRepository;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterFoodDeductionRepository;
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
@DisplayName("Salary travel deduction unit tests")
class SalaryTravelDeductionTest {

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

    private static final String EMP_NO = "EMP2001";
    private static final YearMonth PAY_MONTH = YearMonth.of(2026, 8); // 31 days
    private static final Integer CATEGORY_ID = 1;
    private static final BigDecimal TRAVEL_RATE_PER_DAY = new BigDecimal("40.00");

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

        // 2. Contracted salary components (Basic = 25,000)
        MasterVariable basicVar = new MasterVariable();
        basicVar.setId(1);
        basicVar.setVariableName("BASIC");
        basicVar.setType(0); // 0 = EARNING
        basicVar.setPf(false);
        basicVar.setEsi(false);

        SalaryAssignmentVariable assignmentVar = new SalaryAssignmentVariable();
        assignmentVar.setVariable(basicVar);
        assignmentVar.setCalculatedAmount(new BigDecimal("25000.00"));

        EmpSalaryAssignment assignment = new EmpSalaryAssignment();
        assignment.setSalaryCategory(category);
        assignment.setBasicSalary(new BigDecimal("25000.00"));
        assignment.setVariables(List.of(assignmentVar));
        ctx.activeAssignmentByEmp.put(EMP_NO, assignment);

        // 3. Benefit detail (statutory flags)
        EmpBenefitDetail benefit = new EmpBenefitDetail();
        benefit.setIsPf(false);
        benefit.setIsEsi(false);
        ctx.benefitDetailByEmp.put(EMP_NO, benefit);

        // 4. Travel deduction assignment: rate = 40.00/day
        MasterTravelDeduction travelMaster = new MasterTravelDeduction();
        travelMaster.setSalaryCategory(category);
        travelMaster.setDeductionAmountPerDay(TRAVEL_RATE_PER_DAY);

        EmpTravelDeductionAssignment travelAssignment = new EmpTravelDeductionAssignment();
        travelAssignment.setEmployee(emp);
        travelAssignment.setTravelDeduction(travelMaster);
        ctx.travelDeductionsByEmp.put(EMP_NO, List.of(travelAssignment));
    }

    @Test
    @DisplayName("Travel deduction includes both present days and worked holidays: (present + holidayWorked) * rate")
    void testTravelDeductionIncludesBothPresentAndHolidayWorkedDays() {
        // Attendance: 20 present days, 2 holiday worked days, 1 unworked holiday, 4 week offs
        EmpAttendMonthlySummary attendance = EmpAttendMonthlySummary.builder()
                .presentDays(new BigDecimal("20.00"))
                .holidayWorkedDays(2)
                .holidayDays(1)
                .weekOffDays(4)
                .leaveDays(BigDecimal.ZERO)
                .build();
        ctx.monthlyAttendanceByEmp.put(EMP_NO, attendance);

        PayrollRunEntry entry = salaryCalculationService.computeForEmployee(
                emp, PAY_MONTH.toString(), PAY_MONTH, null, ctx);

        assertNotNull(entry, "Payroll entry should be generated");

        Optional<PayrollRunEntryLine> travelLine = entry.getLines().stream()
                .filter(l -> "Travel Deduction".equals(l.getVariableName()))
                .findFirst();

        assertTrue(travelLine.isPresent(), "Travel Deduction line must be present");

        // Expected: (20 worked + 2 holiday worked) = 22 days * 40.00 = 880.00
        BigDecimal expectedDeduction = new BigDecimal("22.00").multiply(TRAVEL_RATE_PER_DAY);
        assertEquals(0, expectedDeduction.compareTo(travelLine.get().getAmount()),
                "Travel deduction must include both present and holiday worked days: (20 + 2) * 40 = 880.00");
    }

    @Test
    @DisplayName("Travel deduction with zero holiday worked days charges strictly for present days")
    void testTravelDeductionWithZeroHolidayWorkedDays() {
        // Attendance: 22 present days, 0 holiday worked days
        EmpAttendMonthlySummary attendance = EmpAttendMonthlySummary.builder()
                .presentDays(new BigDecimal("22.00"))
                .holidayWorkedDays(0)
                .holidayDays(1)
                .weekOffDays(4)
                .leaveDays(BigDecimal.ZERO)
                .build();
        ctx.monthlyAttendanceByEmp.put(EMP_NO, attendance);

        PayrollRunEntry entry = salaryCalculationService.computeForEmployee(
                emp, PAY_MONTH.toString(), PAY_MONTH, null, ctx);

        assertNotNull(entry);

        BigDecimal travelAmount = entry.getLines().stream()
                .filter(l -> "Travel Deduction".equals(l.getVariableName()))
                .map(PayrollRunEntryLine::getAmount)
                .findFirst()
                .orElse(BigDecimal.ZERO);

        // Expected: 22 days * 40.00 = 880.00
        assertEquals(0, new BigDecimal("880.00").compareTo(travelAmount),
                "Travel deduction must equal presentDays * rate when no holidays are worked");
    }

    @Test
    @DisplayName("Bus stopped on the 8th: only worked days up to the 8th are charged")
    void testTravelChargedOnlyUpToTillDate() {
        ctx.travelDeductionsByEmp.get(EMP_NO).get(0).setEffectiveTo(PAY_MONTH.atDay(8));
        assertTravelAmount("320.00"); // 8 days x 40
    }

    @Test
    @DisplayName("Stopped and rejoined in the same month: each period charges its own days")
    void testTwoTravelPeriodsInOneMonth() {
        EmpTravelDeductionAssignment first = ctx.travelDeductionsByEmp.get(EMP_NO).get(0);
        first.setEffectiveTo(PAY_MONTH.atDay(8));
        EmpTravelDeductionAssignment second = new EmpTravelDeductionAssignment();
        second.setEmployee(emp);
        second.setTravelDeduction(first.getTravelDeduction());
        second.setEffectiveFrom(PAY_MONTH.atDay(21));
        ctx.travelDeductionsByEmp.put(EMP_NO, List.of(first, second));
        assertTravelAmount("720.00"); // (8 + 10 days) x 40, the 25th is absent
    }

    /** Present every day of the 31 except the 25th. */
    private void assertTravelAmount(String expected) {
        ctx.monthlyAttendanceByEmp.put(EMP_NO, EmpAttendMonthlySummary.builder()
                .presentDays(new BigDecimal("30.00"))
                .holidayWorkedDays(0)
                .holidayDays(0)
                .weekOffDays(0)
                .leaveDays(BigDecimal.ZERO)
                .build());
        ctx.travelDailyByEmp.put(EMP_NO, java.util.stream.IntStream.rangeClosed(1, 31)
                .mapToObj(d -> {
                    EmpAttendDailySummary day = new EmpAttendDailySummary();
                    day.setAttendDate(PAY_MONTH.atDay(d));
                    day.setStatus(d == 25 ? "ABSENT" : "PRESENT");
                    return day;
                })
                .toList());

        PayrollRunEntry entry = salaryCalculationService.computeForEmployee(
                emp, PAY_MONTH.toString(), PAY_MONTH, null, ctx);

        BigDecimal travelAmount = entry.getLines().stream()
                .filter(l -> "Travel Deduction".equals(l.getVariableName()))
                .map(PayrollRunEntryLine::getAmount)
                .findFirst()
                .orElse(BigDecimal.ZERO);
        assertEquals(0, new BigDecimal(expected).compareTo(travelAmount), "was " + travelAmount);
    }

    @Test
    @DisplayName("Travel deduction is skipped when ad-hoc travel allowance/deduction is present")
    void testTravelDeductionSkippedWhenAdHocTravelPresent() {
        EmpAttendMonthlySummary attendance = EmpAttendMonthlySummary.builder()
                .presentDays(new BigDecimal("20.00"))
                .holidayWorkedDays(1)
                .holidayDays(1)
                .weekOffDays(4)
                .leaveDays(BigDecimal.ZERO)
                .build();
        ctx.monthlyAttendanceByEmp.put(EMP_NO, attendance);

        // Add ad-hoc travel deduction
        EmpAllowanceDeduction adHoc = new EmpAllowanceDeduction();
        adHoc.setPayMonth(PAY_MONTH.toString());
        adHoc.setVariableName("Fixed Bus Travel Pass");
        adHoc.setVariableType("DEDUCTION");
        adHoc.setAmount(new BigDecimal("500.00"));
        ctx.customDeductionsByEmp.put(EMP_NO, List.of(adHoc));

        PayrollRunEntry entry = salaryCalculationService.computeForEmployee(
                emp, PAY_MONTH.toString(), PAY_MONTH, null, ctx);

        assertNotNull(entry);

        // Standard "Travel Deduction" line should NOT be generated
        Optional<PayrollRunEntryLine> standardTravelLine = entry.getLines().stream()
                .filter(l -> "Travel Deduction".equals(l.getVariableName()))
                .findFirst();

        assertFalse(standardTravelLine.isPresent(),
                "Standard automatic travel deduction should be skipped when ad-hoc travel entry is present");

        // Ad-hoc line should be present
        Optional<PayrollRunEntryLine> adHocLine = entry.getLines().stream()
                .filter(l -> "Fixed Bus Travel Pass".equals(l.getVariableName()))
                .findFirst();

        assertTrue(adHocLine.isPresent(), "Ad-hoc travel pass deduction should be itemised on the payslip");
        assertEquals(0, new BigDecimal("500.00").compareTo(adHocLine.get().getAmount()));
    }
}
