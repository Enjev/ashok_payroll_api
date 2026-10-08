package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.employee.EmpBenefitDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterSalaryCalculationSetting;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.entity.salary.EmpAllowanceDeduction;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.salary.PayrollRunEntry;
import com.jeevantech.payroll.entity.salary.PayrollRunEntryLine;
import com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable;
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
@DisplayName("Salary attendance reward is paid only as an assigned variable")
class SalaryAttendanceRewardTest {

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

    private static final String EMP_NO = "EMP3001";
    private static final YearMonth PAY_MONTH = YearMonth.of(2026, 8); // 31 days
    private static final Integer CATEGORY_ID = 1;
    private static final BigDecimal ATTENDANCE_REWARD_AMOUNT = new BigDecimal("1000.00");
    private static final BigDecimal BASIC_SALARY = new BigDecimal("20000.00");

    private EmpMaster emp;
    private SalaryCalculationContext ctx;
    private MasterSalaryCategory category;

    @BeforeEach
    void setUp() {
        emp = new EmpMaster();
        emp.setEmpNo(EMP_NO);

        ctx = new SalaryCalculationContext();

        // 1. Category and calculation settings
        category = new MasterSalaryCategory();
        category.setId(CATEGORY_ID);
        category.setCategoryName("Staff");

        MasterSalaryCalculationSetting setting = new MasterSalaryCalculationSetting();
        setting.setSalaryType("Monthly");
        setting.setCalculationType("Actual Month Days");
        ctx.calcSettingByCategory.put(CATEGORY_ID, setting);

        // 2. Contracted salary components (Basic = 20,000, no PF/ESI)
        MasterVariable basicVar = new MasterVariable();
        basicVar.setId(1);
        basicVar.setVariableName("BASIC");
        basicVar.setType(0); // 0 = EARNING
        basicVar.setPf(false);
        basicVar.setEsi(false);

        SalaryAssignmentVariable assignmentVar = new SalaryAssignmentVariable();
        assignmentVar.setVariable(basicVar);
        assignmentVar.setCalculatedAmount(BASIC_SALARY);

        EmpSalaryAssignment assignment = new EmpSalaryAssignment();
        assignment.setSalaryCategory(category);
        assignment.setBasicSalary(BASIC_SALARY);
        assignment.setVariables(List.of(assignmentVar));
        ctx.activeAssignmentByEmp.put(EMP_NO, assignment);

        // 3. Benefit detail (statutory flags)
        EmpBenefitDetail benefit = new EmpBenefitDetail();
        benefit.setIsPf(false);
        benefit.setIsEsi(false);
        ctx.benefitDetailByEmp.put(EMP_NO, benefit);
    }

    private void fullAttendance() {
        ctx.monthlyAttendanceByEmp.put(EMP_NO, EmpAttendMonthlySummary.builder()
                .presentDays(new BigDecimal("27.00"))
                .holidayWorkedDays(0)
                .holidayDays(0)
                .weekOffDays(4)
                .leaveDays(BigDecimal.ZERO)
                .build());
    }

    @Test
    @DisplayName("1. No attendance reward is paid unless it is assigned as a variable")
    void testNoAttendanceRewardWithoutAssignedVariable() {
        fullAttendance();

        PayrollRunEntry entry = salaryCalculationService.computeForEmployee(
                emp, PAY_MONTH.toString(), PAY_MONTH, null, ctx);

        assertNotNull(entry, "Payroll entry should be generated");
        boolean hasReward = entry.getLines().stream()
                .anyMatch(l -> l.getVariableName() != null && l.getVariableName().toLowerCase().contains("attendance"));
        assertFalse(hasReward, "No automatic attendance reward line should exist");
        assertEquals(0, BASIC_SALARY.compareTo(entry.getGrossEarnings()),
                "Gross earnings should be the contracted basic only");
    }

    @Test
    @DisplayName("2. An assigned attendance variable is paid exactly once under its own name")
    void testAssignedAttendanceVariablePaidOnce() {
        fullAttendance();

        EmpAllowanceDeduction adHoc = new EmpAllowanceDeduction();
        adHoc.setPayMonth(PAY_MONTH.toString());
        adHoc.setVariableName("Attendance Incentive");
        adHoc.setVariableType("INCENTIVE");
        adHoc.setAmount(ATTENDANCE_REWARD_AMOUNT);
        ctx.customDeductionsByEmp.put(EMP_NO, List.of(adHoc));

        PayrollRunEntry entry = salaryCalculationService.computeForEmployee(
                emp, PAY_MONTH.toString(), PAY_MONTH, null, ctx);

        assertNotNull(entry, "Payroll entry should be generated");
        List<PayrollRunEntryLine> lines = entry.getLines().stream()
                .filter(l -> l.getVariableName() != null && l.getVariableName().toLowerCase().contains("attendance"))
                .toList();
        assertEquals(1, lines.size(), "Exactly one attendance line expected");
        assertEquals("Attendance Incentive", lines.get(0).getVariableName());
        assertEquals("EARNING", lines.get(0).getLineType());
        assertEquals(0, BASIC_SALARY.add(ATTENDANCE_REWARD_AMOUNT).compareTo(entry.getGrossEarnings()),
                "Gross earnings should be basic + the assigned incentive (21000.00)");
    }
}
