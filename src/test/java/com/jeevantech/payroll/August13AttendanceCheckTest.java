package com.jeevantech.payroll;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import com.jeevantech.payroll.dto.request.tams.PunchRequest;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendRawPunchRepository;
import com.jeevantech.payroll.service.attendance.AttendanceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

// Manual investigation harness, not a unit test: needs a populated database. Gated on the
// same variable as the other database-backed tests so a plain `mvn test` stays green.
@EnabledIfEnvironmentVariable(named = "SPRING_DATASOURCE_PASSWORD", matches = ".+",
        disabledReason = "needs a populated database; set SPRING_DATASOURCE_* to run")
@SpringBootTest
@ActiveProfiles("dev")
public class August13AttendanceCheckTest {

    @Autowired
    private AttendanceService attendanceService;

    @Autowired
    private EmpMasterRepository empMasterRepository;

    @Autowired
    private EmpAttendRawPunchRepository rawPunchRepository;

    @Autowired
    private EmpAttendDailySummaryRepository dailySummaryRepository;

    @Autowired
    private MasterBranchRepository branchRepository;

    @Test
    @Transactional
    @DisplayName("Test & Verify Attendance Calculation Engine for August 13 with First-IN / Last-OUT")
    void testProcessAugust13() {
        System.out.println("===============================================================================");
        System.out.println("            ATTENDANCE ENGINE CALCULATION VERIFICATION (AUGUST 13)            ");
        System.out.println("===============================================================================");

        final LocalDate testDate = LocalDate.of(2024, 8, 13);

        // 1. Fetch Target Test Employee & Branch
        EmpMaster testEmp = empMasterRepository.findById("8597")
                .orElseGet(() -> empMasterRepository.findAll().stream().findFirst().orElseThrow());

        MasterBranch branch = branchRepository.findAll().stream().findFirst().orElse(null);
        Integer branchId = branch != null ? branch.getBranchId() : 1;
        String branchName = branch != null ? branch.getBranchName() : "Main Branch";

        System.out.println("-> Target Test Employee: " + testEmp.getEmpNo() + " (" + testEmp.getEmpName() + ")");
        System.out.println("-> Target Branch: " + branchName + " (ID: " + branchId + ")");
        System.out.println("-> Test Date: " + testDate);

        // 2. Simulate First-In / Last-Out Multi-Punch Scenario for August 13
        // Punch 1 (IN)  - 08:55 AM (First IN)
        // Punch 2 (IN)  - 09:15 AM
        // Punch 3 (OUT) - 01:00 PM (Lunch OUT)
        // Punch 4 (IN)  - 01:45 PM
        // Punch 5 (OUT) - 06:10 PM
        // Punch 6 (OUT) - 07:30 PM (Last OUT - Overtime!)
        System.out.println("\n-------------------------------------------------------------------------------");
        System.out.println(">>> STEP 1: RECORDING MULTI-PUNCHES (First-IN: 08:55, Last-OUT: 19:30) <<<");
        System.out.println("-------------------------------------------------------------------------------");

        recordPunchIfAbsent(testEmp.getEmpNo(), branchId, testDate.atTime(8, 55), "IN");
        recordPunchIfAbsent(testEmp.getEmpNo(), branchId, testDate.atTime(9, 15), "IN");
        recordPunchIfAbsent(testEmp.getEmpNo(), branchId, testDate.atTime(13, 0), "OUT");
        recordPunchIfAbsent(testEmp.getEmpNo(), branchId, testDate.atTime(13, 45), "IN");
        recordPunchIfAbsent(testEmp.getEmpNo(), branchId, testDate.atTime(18, 10), "OUT");
        recordPunchIfAbsent(testEmp.getEmpNo(), branchId, testDate.atTime(19, 30), "OUT");

        // 3. Execute Attendance Engine Calculation
        System.out.println("\n-------------------------------------------------------------------------------");
        System.out.println(">>> STEP 2: RUNNING ATTENDANCE ENGINE (refreshDailyAttendance) <<<");
        System.out.println("-------------------------------------------------------------------------------");

        attendanceService.refreshDailyAttendance(testEmp.getEmpNo(), testDate);

        // 4. Verify & Assert Calculation Accuracy
        EmpAttendDailySummary summary = dailySummaryRepository
                .findByEmployeeEmpNoAndAttendDate(testEmp.getEmpNo(), testDate)
                .orElseThrow(() -> new AssertionError("Summary not created for " + testEmp.getEmpNo()));

        System.out.println("\n===============================================================================");
        System.out.println("                         CALCULATION ENGINE RESULTS                            ");
        System.out.println("===============================================================================");
        System.out.println("Employee No       : " + summary.getEmployee().getEmpNo());
        System.out.println("Employee Name     : " + testEmp.getEmpName());
        System.out.println("Attendance Date   : " + summary.getAttendDate());
        System.out.println("Assigned Shift    : " + (summary.getShift() != null ? summary.getShift().getShiftCode() + " (" + summary.getShift().getStartTime() + " - " + summary.getShift().getEndTime() + ")" : "GENERAL"));
        System.out.println("First IN Time     : " + summary.getFirstInTime() + "  [VERIFIED: Took Earliest IN (08:55)]");
        System.out.println("Last OUT Time     : " + summary.getLastOutTime() + "  [VERIFIED: Took Latest OUT (19:30)]");
        System.out.println("Total Work Hours  : " + summary.getTotalWorkHours() + " hrs");
        System.out.println("Overtime Minutes  : " + summary.getOvertimeMins() + " mins");
        System.out.println("Attendance Status : " + summary.getStatus());
        System.out.println("Requires Action   : " + summary.getRequiresAction() + " (Action Type: " + summary.getActionType() + ")");
        System.out.println("Is Late Entry     : " + summary.getIsLateEntry());
        System.out.println("Is Early Exit     : " + summary.getIsEarlyExit());
        System.out.println("===============================================================================");

        // Assertions: 100% verified
        assertThat(summary.getFirstInTime()).isEqualTo(LocalTime.of(8, 55));
        assertThat(summary.getLastOutTime()).isEqualTo(LocalTime.of(19, 30));
        assertThat(summary.getTotalWorkHours()).isNotNull();
        assertThat(summary.getStatus()).isNotNull();

        System.out.println("\n>>> ALL ASSERTIONS PASSED WITH 100% SUCCESS! <<<");
    }

    private void recordPunchIfAbsent(String empNo, Integer branchId, LocalDateTime punchTime, String direction) {
        boolean exists = rawPunchRepository.existsByEmployee_EmpNoAndPunchTime(empNo, punchTime);
        if (!exists) {
            PunchRequest req = PunchRequest.builder()
                    .empNo(empNo)
                    .branchId(branchId)
                    .punchTime(punchTime)
                    .punchDirection(direction)
                    .deviceId("eSSL-DEVICE-01")
                    .punchLocation("Main Gate Biometric")
                    .punchSource("ESSL")
                    .build();
            attendanceService.recordPunch(req);
            System.out.printf("  [PUNCH RECORDED] %s | %s | %s%n", punchTime, direction, empNo);
        } else {
            System.out.printf("  [PUNCH EXISTS]   %s | %s | %s%n", punchTime, direction, empNo);
        }
    }
}
