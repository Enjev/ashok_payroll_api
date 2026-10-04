package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.employee.EmpBenefitDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterAttendanceReward;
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
@DisplayName("Salary attendance reward calculation and deduplication unit tests")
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

        // 4. Master Attendance Reward rule: 0 to 0 leaves => 1000.00
        MasterAttendanceReward masterReward = new MasterAttendanceReward();
        masterReward.setId(1);
        masterReward.setSalaryCategory(category);
        masterReward.setMinLeaves(BigDecimal.ZERO);
        masterReward.setMaxLeaves(BigDecimal.ZERO);
        masterReward.setRewardAmount(ATTENDANCE_REWARD_AMOUNT);
        masterReward.setStatus(1);
        ctx.attendanceRewardsByCategoryId.put(CATEGORY_ID, List.of(masterReward));
    }

    @Test
    @DisplayName("1. Automatic Master Attendance Reward is applied when NO ad-hoc attendance reward is assigned")
    void testAutomaticMasterAttendanceRewardAppliedWhenNoAdHoc() {
        // Full attendance: 27 present, 4 week offs = 31 days (0 leaves, 0 absent)
        EmpAttendMonthlySummary attendance = EmpAttendMonthlySummary.builder()
                .presentDays(new BigDecimal("27.00"))
                .holidayWorkedDays(0)
                .holidayDays(0)
                .weekOffDays(4)
                .leaveDays(BigDecimal.ZERO)
                .build();
        ctx.monthlyAttendanceByEmp.put(EMP_NO, attendance);

        PayrollRunEntry entry = salaryCalculationService.computeForEmployee(
                emp, PAY_MONTH.toString(), PAY_MONTH, null, ctx);

        assertNotNull(entry, "Payroll entry should be generated");

        // "Attendance Reward" line must be present from engine
        Optional<PayrollRunEntryLine> rewardLine = entry.getLines().stream()
                .filter(l -> "Attendance Reward".equals(l.getVariableName()))
                .findFirst();

        assertTrue(rewardLine.isPresent(), "Master Attendance Reward line should be present");
        assertEquals(0, ATTENDANCE_REWARD_AMOUNT.compareTo(rewardLine.get().getAmount()),
                "Reward line amount should match master setting (1000.00)");
        assertEquals("EARNING", rewardLine.get().getLineType(),
                "Master Attendance Reward line type should be EARNING");

        // Total gross must be Basic (20,000) + Attendance Reward (1,000) = 21,000
        BigDecimal expectedGross = BASIC_SALARY.add(ATTENDANCE_REWARD_AMOUNT);
        assertEquals(0, expectedGross.compareTo(entry.getGrossEarnings()),
                "Gross earnings should include the automatic Attendance Reward exactly once (21000.00)");
    }

    @Test
    @DisplayName("2. Master Attendance Reward is skipped when Ad-Hoc Attendance Reward is assigned (NO double counting)")
    void testMasterAttendanceRewardSkippedWhenAdHocAttendanceRewardPresent() {
        // Full attendance: 0 leaves (eligible for master reward)
        EmpAttendMonthlySummary attendance = EmpAttendMonthlySummary.builder()
                .presentDays(new BigDecimal("27.00"))
                .holidayWorkedDays(0)
                .holidayDays(0)
                .weekOffDays(4)
                .leaveDays(BigDecimal.ZERO)
                .build();
        ctx.monthlyAttendanceByEmp.put(EMP_NO, attendance);

        // Assign Ad-Hoc Attendance Reward via Assign Allowance & Deductions
        EmpAllowanceDeduction adHocReward = new EmpAllowanceDeduction();
        adHocReward.setPayMonth(PAY_MONTH.toString());
        adHocReward.setVariableName("Attendance Reward");
        adHocReward.setVariableType("INCENTIVE");
        adHocReward.setAmount(ATTENDANCE_REWARD_AMOUNT);
        ctx.customDeductionsByEmp.put(EMP_NO, List.of(adHocReward));

        PayrollRunEntry entry = salaryCalculationService.computeForEmployee(
                emp, PAY_MONTH.toString(), PAY_MONTH, null, ctx);

        assertNotNull(entry, "Payroll entry should be generated");

        // Exactly ONE Attendance Reward line must exist across all lines
        List<PayrollRunEntryLine> rewardLines = entry.getLines().stream()
                .filter(l -> l.getVariableName() != null && l.getVariableName().toLowerCase().contains("attendance reward"))
                .toList();

        assertEquals(1, rewardLines.size(),
                "There should be ONLY ONE Attendance Reward line on the payslip, not duplicated");

        // The line must be the ad-hoc allowance line
        PayrollRunEntryLine singleLine = rewardLines.get(0);
        assertEquals(0, ATTENDANCE_REWARD_AMOUNT.compareTo(singleLine.getAmount()));
        // Ad-hoc allowances are stored as earnings so they show on the earnings side of the payslip.
        assertEquals("EARNING", singleLine.getLineType(),
                "Ad-hoc line type should be EARNING");

        // Crucial: Gross earnings must be 21,000, NOT 22,000 (which was the bug before our fix)
        BigDecimal expectedGross = BASIC_SALARY.add(ATTENDANCE_REWARD_AMOUNT);
        assertEquals(0, expectedGross.compareTo(entry.getGrossEarnings()),
                "Gross earnings must NOT be inflated by duplicate attendance reward (expected 21000.00, not 22000.00)");
    }

    @Test
    @DisplayName("3. Master Attendance Reward is skipped when Ad-Hoc 'Attendance Incentive' is assigned")
    void testMasterAttendanceRewardSkippedWhenAdHocAttendanceIncentivePresent() {
        EmpAttendMonthlySummary attendance = EmpAttendMonthlySummary.builder()
                .presentDays(new BigDecimal("27.00"))
                .holidayWorkedDays(0)
                .holidayDays(0)
                .weekOffDays(4)
                .leaveDays(BigDecimal.ZERO)
                .build();
        ctx.monthlyAttendanceByEmp.put(EMP_NO, attendance);

        // Assign Ad-Hoc with name "Monthly Attendance Incentive"
        BigDecimal customIncentiveAmount = new BigDecimal("1500.00");
        EmpAllowanceDeduction adHocIncentive = new EmpAllowanceDeduction();
        adHocIncentive.setPayMonth(PAY_MONTH.toString());
        adHocIncentive.setVariableName("Monthly Attendance Incentive");
        adHocIncentive.setVariableType("ALLOWANCE");
        adHocIncentive.setAmount(customIncentiveAmount);
        ctx.customDeductionsByEmp.put(EMP_NO, List.of(adHocIncentive));

        PayrollRunEntry entry = salaryCalculationService.computeForEmployee(
                emp, PAY_MONTH.toString(), PAY_MONTH, null, ctx);

        assertNotNull(entry);

        // Master Attendance Reward (1000) should NOT be added
        Optional<PayrollRunEntryLine> masterRewardLine = entry.getLines().stream()
                .filter(l -> "Attendance Reward".equals(l.getVariableName()) && "EARNING".equals(l.getLineType()))
                .findFirst();
        assertFalse(masterRewardLine.isPresent(),
                "Master attendance reward must be skipped when ad-hoc attendance incentive is present");

        // Gross earnings should be 20,000 + 1,500 = 21,500 (NOT 22,500)
        BigDecimal expectedGross = BASIC_SALARY.add(customIncentiveAmount);
        assertEquals(0, expectedGross.compareTo(entry.getGrossEarnings()),
                "Gross earnings should only include the ad-hoc incentive (21500.00)");
    }

    @Test
    @DisplayName("4. When employee has leaves exceeding maxLeaves, Attendance Reward is NOT granted")
    void testAttendanceRewardNotGrantedWhenLeavesExceedMax() {
        // Attendance with 2 leaves (minLeaves=0, maxLeaves=0)
        EmpAttendMonthlySummary attendance = EmpAttendMonthlySummary.builder()
                .presentDays(new BigDecimal("25.00"))
                .holidayWorkedDays(0)
                .holidayDays(0)
                .weekOffDays(4)
                .leaveDays(new BigDecimal("2.00"))
                .build();
        ctx.monthlyAttendanceByEmp.put(EMP_NO, attendance);

        PayrollRunEntry entry = salaryCalculationService.computeForEmployee(
                emp, PAY_MONTH.toString(), PAY_MONTH, null, ctx);

        assertNotNull(entry);

        // No attendance reward line should exist
        boolean hasAttendanceReward = entry.getLines().stream()
                .anyMatch(l -> l.getVariableName() != null && l.getVariableName().toLowerCase().contains("attendance reward"));
        assertFalse(hasAttendanceReward, "No attendance reward should be awarded when employee exceeded max leaves");
    }
}
