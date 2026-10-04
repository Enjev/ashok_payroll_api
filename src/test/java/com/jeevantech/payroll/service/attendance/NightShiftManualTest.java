package com.jeevantech.payroll.service.attendance;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import com.jeevantech.payroll.dto.request.tams.PunchRequest;
import com.jeevantech.payroll.dto.response.tams.AttendanceSummaryResponse;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.LocalDateTime;

// Manual investigation harness, not a unit test: needs a populated database. Gated on the
// same variable as the other database-backed tests so a plain `mvn test` stays green.
@EnabledIfEnvironmentVariable(named = "SPRING_DATASOURCE_PASSWORD", matches = ".+",
        disabledReason = "needs a populated database; set SPRING_DATASOURCE_* to run")
@SpringBootTest
@ActiveProfiles("dev")
public class NightShiftManualTest {

    @Autowired
    private AttendanceService attendanceService;

    @Autowired
    private EmpMasterRepository empMasterRepository;

    @Test
    public void runManualTest() {
        System.out.println("\n\n================= NIGHT SHIFT MANUAL TEST =================\n");

        // 1. Get an active employee
        EmpMaster emp = empMasterRepository.findAll().stream()
                .filter(e -> "ACTIVE".equals(e.getStatus()))
                .findFirst()
                .orElseThrow(() -> new RuntimeException("No active employee found"));

        System.out.println("Selected Employee: " + emp.getEmpNo() + " - " + emp.getEmpName());

        // 2. Set up times
        LocalDateTime inTime = LocalDateTime.now().minusDays(2).withHour(22).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime outTime = inTime.plusHours(7); // 5 AM next day
        LocalDateTime lateOutTime = inTime.plusDays(1).plusHours(8).plusMinutes(30); // 6:30 AM next day

        // 3. Punch IN
        PunchRequest inPunch = new PunchRequest();
        inPunch.setEmpNo(emp.getEmpNo());
        inPunch.setBranchId(1);
        inPunch.setPunchTime(inTime);
        inPunch.setPunchDirection("IN");

        System.out.println("\nPunching IN at: " + inTime);
        AttendanceSummaryResponse inResponse = attendanceService.recordPunch(inPunch);
        System.out.println("Resulting Attendance Date: " + inResponse.getAttendDate());
        System.out.println("Shift Assisgned: " + (inResponse.getShiftName() != null ? inResponse.getShiftName() : "None"));

        // 4. Punch OUT (5 AM)
        PunchRequest outPunch = new PunchRequest();
        outPunch.setEmpNo(emp.getEmpNo());
        outPunch.setBranchId(1);
        outPunch.setPunchTime(outTime);
        outPunch.setPunchDirection("OUT");

        System.out.println("\nPunching OUT at: " + outTime);
        AttendanceSummaryResponse outResponse = attendanceService.recordPunch(outPunch);
        System.out.println("Resulting Attendance Date for OUT: " + outResponse.getAttendDate());

        // 5. Punch OUT Late (6:30 AM)
        PunchRequest lateOutPunch = new PunchRequest();
        lateOutPunch.setEmpNo(emp.getEmpNo());
        lateOutPunch.setBranchId(1);
        lateOutPunch.setPunchTime(lateOutTime);
        lateOutPunch.setPunchDirection("OUT");

        System.out.println("\nPunching LATE OUT at: " + lateOutTime);
        AttendanceSummaryResponse lateOutResponse = attendanceService.recordPunch(lateOutPunch);
        System.out.println("Resulting Attendance Date for LATE OUT: " + lateOutResponse.getAttendDate());

        System.out.println("\n===========================================================\n\n");
    }
}
