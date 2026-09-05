package com.jeevantech.payroll.service.salary.engine;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.salary.PayrollRunEntry;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.service.salary.SalaryCalculationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@EnabledIfEnvironmentVariable(named = "SPRING_DATASOURCE_PASSWORD", matches = ".+",
        disabledReason = "Needs a live database; set SPRING_DATASOURCE_PASSWORD to enable.")
@DisplayName("Comprehensive 12-Employee Scenario Verification Test")
public class ComprehensiveScenarioVerificationTest {

    @Autowired private SalaryCalculationService salaryCalculationService;
    @Autowired private EmpMasterRepository empMasterRepository;

    private static final YearMonth PAY_MONTH = YearMonth.of(2026, 8);
    private static final List<String> TEST_EMPS = List.of(
            "11212", "10382", "10529", "10063", "10089", "10115",
            "10159", "10187", "10212", "10331", "10347", "10386"
    );

    @Test
    @Order(1)
    @DisplayName("Verify all 12 test employees compute accurately across all business scenarios")
    void testAllScenariosEndToEnd() {
        // 1. Build context in production mode (verifies all 12 are FINALIZED in emp_attend_monthly_summary)
        SalaryCalculationService.SalaryCalculationContext ctx =
                salaryCalculationService.buildContext(TEST_EMPS, PAY_MONTH.toString(), PAY_MONTH, true);

        assertNotNull(ctx, "Context must build successfully");
        assertEquals(0, ctx.skippedWithReason.size(), "No employee should be skipped in production context: " + ctx.skippedWithReason);
        assertEquals(12, ctx.monthlyAttendanceByEmp.size(), "All 12 employees must have finalized monthly attendance");

        System.out.println("=================================================================================================================================");
        System.out.printf("%-7s | %-6s | %-4s | %-4s | %-9s | %-6s | %-4s | %-4s | %-4s | %-4s | %-4s | %-7s | %s%n",
                "EMP_NO", "TYPE", "DEN", "PAID", "GROSS", "REWARD", "FOOD", "TRVL", "ADV", "PF", "ESI", "NET_PAY", "SCENARIO VERIFIED");
        System.out.println("=================================================================================================================================");

        for (String empNo : TEST_EMPS) {
            EmpMaster emp = ctx.employeeByEmpNo.get(empNo);
            assertNotNull(emp, "Employee must exist: " + empNo);

            PayrollRunEntry entry = salaryCalculationService.computeForEmployee(emp, PAY_MONTH.toString(), PAY_MONTH, null, ctx);
            assertNotNull(entry, "Entry must not be null for " + empNo);

            // Extract lines
            Map<String, BigDecimal> earnings = new java.util.HashMap<>();
            Map<String, BigDecimal> deductions = new java.util.HashMap<>();
            for (var line : entry.getLines()) {
                if ("EARNING".equalsIgnoreCase(line.getLineType()) || "ALLOWANCE".equalsIgnoreCase(line.getLineType())) {
                    earnings.put(line.getVariableName(), line.getAmount());
                } else {
                    deductions.put(line.getVariableName(), line.getAmount());
                }
            }

            BigDecimal reward = earnings.getOrDefault("Attendance Reward", earnings.getOrDefault("Attendance Incentive", BigDecimal.ZERO));
            BigDecimal food = deductions.getOrDefault("Food Deduction", deductions.getOrDefault("Mess Fee", BigDecimal.ZERO));
            BigDecimal travel = deductions.getOrDefault("Travel Deduction", deductions.getOrDefault("Bus Fee", BigDecimal.ZERO));
            BigDecimal advance = deductions.getOrDefault("Advance", deductions.getOrDefault("Advance Deduction", BigDecimal.ZERO));

            System.out.printf("%-7s | %-6s | %-4d | %-4.1f | %-9.2f | %-6.2f | %-4.2f | %-4.2f | %-4.2f | %-4.2f | %-4.2f | %-7.2f | ",
                    empNo, entry.getSalaryType(), entry.getDenominatorDays(), entry.getPaidWeight(),
                    entry.getGrossEarnings(), reward, food, travel, advance,
                    entry.getPfEmployee(), entry.getEsiEmployee(), entry.getNetPay());

            switch (empNo) {
                case "11212" -> {
                    // Ideal Staff (Monthly), Punctual, PF ceiling capped, ESI capped at 21,000 ceiling
                    assertEquals("MONTHLY", entry.getSalaryType());
                    assertEquals(31, entry.getDenominatorDays());
                    assertEquals(0, entry.getPaidWeight().compareTo(new BigDecimal("31.0")));
                    assertEquals(0, entry.getGrossEarnings().compareTo(new BigDecimal("30000.00")));
                    assertEquals(0, entry.getPfEmployee().compareTo(new BigDecimal("1800.00"))); // Capped at 15k ceiling: 15000 * 12%
                    assertEquals(0, entry.getEsiEmployee().compareTo(new BigDecimal("158.00"))); // Capped at 21k ceiling: 21000 * 0.75% = 157.50 -> 158
                    assertEquals(0, entry.getNetPay().compareTo(new BigDecimal("28042.00")));
                    System.out.println("PASS: Staff 100% Punctual, PF Cap 15k (1800), ESI Capped at 21k (158)");
                }
                case "10382" -> {
                    // Staff (Monthly) with Late Entry and Early Exit within grace, ESI eligible (WA excluded from ESI)
                    assertEquals("MONTHLY", entry.getSalaryType());
                    assertEquals(31, entry.getDenominatorDays());
                    assertEquals(0, entry.getPaidWeight().compareTo(new BigDecimal("31.0")));
                    assertEquals(0, entry.getGrossEarnings().compareTo(new BigDecimal("18000.00")));
                    assertEquals(0, entry.getPfEmployee().compareTo(BigDecimal.ZERO)); // Not PF eligible
                    assertEquals(0, entry.getEsiEmployee().compareTo(new BigDecimal("129.00"))); // 17100 * 0.75% = 128.25 -> 129
                    assertEquals(0, entry.getNetPay().compareTo(new BigDecimal("17871.00")));
                    System.out.println("PASS: Staff Late/Early within grace, ESI Deducted on Flagged Components");
                }
                case "10529" -> {
                    // Staff (Monthly) with 1 Leave and 2 Days Absent (LOP) -> 29 paid days out of 31
                    assertEquals("MONTHLY", entry.getSalaryType());
                    assertEquals(31, entry.getDenominatorDays());
                    assertEquals(0, entry.getPaidWeight().compareTo(new BigDecimal("29.0")));
                    assertEquals(0, entry.getGrossEarnings().compareTo(new BigDecimal("18709.68"))); // 20000 * 29/31
                    assertEquals(0, entry.getPfEmployee().compareTo(new BigDecimal("1459.00")));
                    assertEquals(0, entry.getEsiEmployee().compareTo(new BigDecimal("134.00"))); // ceil(17774.20 * 0.75%)
                    assertEquals(0, entry.getNetPay().compareTo(new BigDecimal("17117.00")));
                    System.out.println("PASS: Staff Paid Leave + Absent (LOP) Proration");
                }
                case "10063" -> {
                    // Worker (Daily), Shift 1 Punctual, 0 leaves -> Top Attendance Reward 1000
                    assertEquals("DAILY", entry.getSalaryType());
                    assertEquals(0, entry.getDenominatorDays());
                    assertEquals(0, entry.getPaidWeight().compareTo(new BigDecimal("26.0")));
                    assertEquals(0, entry.getGrossEarnings().compareTo(new BigDecimal("14520.00"))); // 26 * 520 (13520) + 1000 reward
                    assertEquals(0, reward.compareTo(new BigDecimal("1000.00")));
                    assertEquals(0, entry.getPfEmployee().compareTo(new BigDecimal("1055.00")));
                    assertEquals(0, entry.getEsiEmployee().compareTo(new BigDecimal("97.00")));
                    assertEquals(0, food.compareTo(new BigDecimal("600.00")));
                    assertEquals(0, entry.getNetPay().compareTo(new BigDecimal("12768.00")));
                    System.out.println("PASS: Worker Shift 1, Punctual, Top Attendance Reward 1000");
                }
                case "10089" -> {
                    // Worker (Daily), Shift 2, 1 Paid Leave -> Tier-2 Attendance Reward 700
                    assertEquals("DAILY", entry.getSalaryType());
                    assertEquals(0, entry.getPaidWeight().compareTo(new BigDecimal("26.0"))); // 23 worked + 2 hol + 1 paid leave
                    assertEquals(0, entry.getGrossEarnings().compareTo(new BigDecimal("13830.00"))); // 26 * 505 (13130) + 700 reward
                    assertEquals(0, reward.compareTo(new BigDecimal("700.00")));
                    assertEquals(0, entry.getPfEmployee().compareTo(new BigDecimal("1024.00")));
                    assertEquals(0, entry.getEsiEmployee().compareTo(new BigDecimal("94.00")));
                    assertEquals(0, food.compareTo(new BigDecimal("600.00"))); // 23 worked + 1 leave = 24 * 25
                    assertEquals(0, entry.getNetPay().compareTo(new BigDecimal("12112.00")));
                    System.out.println("PASS: Worker Shift 2, 1 Leave, Tier-2 Reward 700");
                }
                case "10115" -> {
                    // Worker (Daily), Shift 3 Night (Overnight Punch 22:00-06:00) -> Top Reward 1000
                    assertEquals("DAILY", entry.getSalaryType());
                    assertEquals(0, entry.getPaidWeight().compareTo(new BigDecimal("26.0")));
                    assertEquals(0, entry.getGrossEarnings().compareTo(new BigDecimal("14000.00"))); // 26 * 500 (13000) + 1000 reward
                    assertEquals(0, reward.compareTo(new BigDecimal("1000.00")));
                    assertEquals(0, entry.getPfEmployee().compareTo(new BigDecimal("1014.00")));
                    assertEquals(0, entry.getEsiEmployee().compareTo(new BigDecimal("93.00")));
                    assertEquals(0, food.compareTo(new BigDecimal("600.00")));
                    assertEquals(0, entry.getNetPay().compareTo(new BigDecimal("12293.00")));
                    System.out.println("PASS: Night Shift Cross-Midnight Punctual, Top Reward 1000");
                }
                case "10159" -> {
                    // Worker (Daily), Shift 1, Worked Aug 15 Independence Day -> Double Wages (2x)!
                    assertEquals("DAILY", entry.getSalaryType());
                    assertEquals(0, entry.getPaidWeight().compareTo(new BigDecimal("27.0"))); // 24 worked + 1*2.0 hol worked + 1 hol unworked = 27
                    assertEquals(0, entry.getGrossEarnings().compareTo(new BigDecimal("13960.00"))); // 27 * 480 (12960) + 1000 reward
                    assertEquals(0, reward.compareTo(new BigDecimal("1000.00")));
                    assertEquals(0, entry.getPfEmployee().compareTo(new BigDecimal("1011.00")));
                    assertEquals(0, entry.getEsiEmployee().compareTo(new BigDecimal("93.00")));
                    assertEquals(0, food.compareTo(new BigDecimal("625.00"))); // 25 days * 25
                    assertEquals(0, entry.getNetPay().compareTo(new BigDecimal("12231.00")));
                    System.out.println("PASS: Worked Festival Holiday Double Wages (2x Multiplier)");
                }
                case "10187" -> {
                    // Worker (Daily), Shift 2, Half Day (0.5 LOP) + 1 Absent -> 1.5 Leaves -> Tier-3 Reward 400
                    assertEquals("DAILY", entry.getSalaryType());
                    assertEquals(0, entry.getPaidWeight().compareTo(new BigDecimal("24.5")));
                    assertEquals(0, entry.getGrossEarnings().compareTo(new BigDecimal("11425.00"))); // 24.5 * 450 (11025) + 400 reward
                    assertEquals(0, reward.compareTo(new BigDecimal("400.00")));
                    assertEquals(0, entry.getPfEmployee().compareTo(new BigDecimal("860.00")));
                    assertEquals(0, entry.getEsiEmployee().compareTo(new BigDecimal("79.00")));
                    assertEquals(0, food.compareTo(new BigDecimal("562.50"))); // 22.5 * 25
                    assertEquals(0, entry.getNetPay().compareTo(new BigDecimal("9924.00"))); // 9923.50 rounded to whole rupee
                    System.out.println("PASS: Worker Half Day + Absent, Tier-3 Reward 400");
                }
                case "10212" -> {
                    // Worker (Daily), Shift 1, High Absenteeism (4 days absent > 2) -> Reward Disqualified (0)
                    assertEquals("DAILY", entry.getSalaryType());
                    assertEquals(0, entry.getPaidWeight().compareTo(new BigDecimal("22.0"))); // 20 worked + 2 holiday
                    assertEquals(0, entry.getGrossEarnings().compareTo(new BigDecimal("11000.00"))); // 22 * 500
                    assertEquals(0, reward.compareTo(BigDecimal.ZERO)); // Disqualified
                    assertEquals(0, entry.getPfEmployee().compareTo(new BigDecimal("858.00")));
                    assertEquals(0, entry.getEsiEmployee().compareTo(new BigDecimal("79.00")));
                    assertEquals(0, food.compareTo(new BigDecimal("500.00"))); // 20 * 25
                    assertEquals(0, entry.getNetPay().compareTo(new BigDecimal("9563.00")));
                    System.out.println("PASS: High Absenteeism (4 LOP), Attendance Reward Disqualified");
                }
                case "10331" -> {
                    // Worker (Daily), Shift 1, Food (25/day) + Short Distance Bus (10/day)
                    assertEquals("DAILY", entry.getSalaryType());
                    assertEquals(0, entry.getPaidWeight().compareTo(new BigDecimal("26.0")));
                    assertEquals(0, entry.getGrossEarnings().compareTo(new BigDecimal("14520.00"))); // 26 * 520 (13520) + 1000
                    assertEquals(0, food.compareTo(new BigDecimal("600.00"))); // 24 days * 25
                    assertEquals(0, travel.compareTo(new BigDecimal("240.00"))); // 24 worked * 10
                    assertEquals(0, entry.getPfEmployee().compareTo(new BigDecimal("1055.00")));
                    assertEquals(0, entry.getEsiEmployee().compareTo(new BigDecimal("97.00")));
                    assertEquals(0, entry.getNetPay().compareTo(new BigDecimal("12528.00")));
                    System.out.println("PASS: Food Deduction 600 + Short Distance Travel 240");
                }
                case "10347" -> {
                    // Worker (Daily), Shift 2, Long Distance Travel (20/day) + Advance Recovery 1500
                    assertEquals("DAILY", entry.getSalaryType());
                    assertEquals(0, entry.getPaidWeight().compareTo(new BigDecimal("26.0")));
                    assertEquals(0, entry.getGrossEarnings().compareTo(new BigDecimal("14260.00"))); // 26 * 510 (13260) + 1000
                    assertEquals(0, food.compareTo(new BigDecimal("600.00"))); // 24 days * 25
                    assertEquals(0, travel.compareTo(new BigDecimal("480.00"))); // 24 worked * 20
                    assertEquals(0, advance.compareTo(new BigDecimal("1500.00")));
                    assertEquals(0, entry.getPfEmployee().compareTo(new BigDecimal("1034.00")));
                    assertEquals(0, entry.getEsiEmployee().compareTo(new BigDecimal("95.00")));
                    assertEquals(0, entry.getNetPay().compareTo(new BigDecimal("10551.00")));
                    System.out.println("PASS: Long Distance Travel 480 + Food 600 + Advance 1500");
                }
                case "10386" -> {
                    // Worker (Daily), Shift 3 Night, 10 days worked, 14 days absent, Advance 5000 -> Statutory + Advance exceeds earnings
                    assertEquals("DAILY", entry.getSalaryType());
                    assertEquals(0, entry.getPaidWeight().compareTo(new BigDecimal("12.0"))); // 10 worked + 2 holiday
                    assertEquals(0, entry.getGrossEarnings().compareTo(new BigDecimal("4800.00"))); // 12 * 400
                    assertEquals(0, reward.compareTo(BigDecimal.ZERO)); // Disqualified (14 leaves > 2)
                    assertEquals(0, entry.getPfEmployee().compareTo(new BigDecimal("374.00")));
                    assertEquals(0, entry.getEsiEmployee().compareTo(new BigDecimal("35.00")));
                    assertEquals(0, advance.compareTo(new BigDecimal("5000.00")));
                    // Food is capped to 0 because remaining = max(0, 4800 - 409 - 5000) = 0
                    assertEquals(0, food.compareTo(BigDecimal.ZERO));
                    assertEquals(0, entry.getNetPay().compareTo(new BigDecimal("-609.00"))); // Flagged for HR review before disbursement
                    System.out.println("PASS: Advance exceeds earnings, Food capped to 0, Net Pay flagged negative (-609)");
                }
            }
        }
        System.out.println("=================================================================================================================================");
    }
}
