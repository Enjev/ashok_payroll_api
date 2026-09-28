package com.jeevantech.payroll.service.attendance;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import com.jeevantech.payroll.dto.request.tams.PunchRequest;
import com.jeevantech.payroll.dto.response.tams.AttendanceSummaryResponse;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterHoliday;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendRawPunch;
import com.jeevantech.payroll.entity.tams.EmpShiftRoster;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.master.MasterHolidayRepository;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDecideStagingRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendRawPunchRepository;
import com.jeevantech.payroll.repository.tams.EmpShiftRosterRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

// Manual investigation harness, not a unit test: needs a populated database. Gated on the
// same variable as the other database-backed tests so a plain `mvn test` stays green.
@EnabledIfEnvironmentVariable(named = "SPRING_DATASOURCE_PASSWORD", matches = ".+",
        disabledReason = "needs a populated database; set SPRING_DATASOURCE_* to run")
@SpringBootTest
@ActiveProfiles("dev")
public class ComprehensiveAttendanceTest {

    @Autowired private AttendanceService attendanceService;
    @Autowired private EmpMasterRepository empMasterRepository;
    @Autowired private MasterShiftRepository masterShiftRepository;
    @Autowired private EmpShiftRosterRepository rosterRepository;
    @Autowired private EmpAttendRawPunchRepository rawPunchRepository;
    @Autowired private EmpAttendDailySummaryRepository summaryRepository;
    @Autowired private MasterBranchRepository masterBranchRepository;
    @Autowired private EmpAttendDecideStagingRepository decideStagingRepository;
    @Autowired private MasterHolidayRepository holidayRepository;

    private EmpMaster testEmp;
    private MasterShift shift1; // Morning shift, e.g., 09:00 - 18:00
    private MasterShift shift3; // Night shift, e.g., 22:00 - 06:00
    private MasterHoliday testHoliday;

    @BeforeEach
    public void setup() {
        // Find active employee
        testEmp = empMasterRepository.findAll().stream()
                .filter(e -> "ACTIVE".equals(e.getStatus()))
                .findFirst()
                .orElseThrow(() -> new RuntimeException("No active employee found"));

        // Setup shifts
        List<MasterShift> shifts = masterShiftRepository.findAll();
        shift1 = shifts.stream().filter(s -> !s.getIsNextDay() && s.getStartTime().isBefore(LocalTime.of(12, 0))).findFirst().orElse(null);
        shift3 = shifts.stream().filter(MasterShift::getIsNextDay).findFirst().orElse(null);

        System.out.println("==========================================================");
        System.out.println("Setting up Test for Employee: " + testEmp.getEmpNo());
        System.out.println("Using Day Shift: " + (shift1 != null ? shift1.getShiftName() : "N/A"));
        System.out.println("Using Night Shift: " + (shift3 != null ? shift3.getShiftName() : "N/A"));
        System.out.println("==========================================================");
    }

    @AfterEach
    public void cleanup() {
        LocalDate startDate = LocalDate.of(2023, 1, 1);
        LocalDate endDate = LocalDate.of(2023, 1, 15);
        
        List<EmpShiftRoster> rosters = rosterRepository.findByEmployeeEmpNo(testEmp.getEmpNo());
        rosters.removeIf(r -> r.getEffectiveFrom().isBefore(startDate) || r.getEffectiveFrom().isAfter(endDate));
        rosterRepository.deleteAll(rosters);
        
        // Cleanup summaries
        List<EmpAttendDailySummary> allSummaries = summaryRepository.findAll(); // Small enough for test
        allSummaries.removeIf(s -> !s.getEmployee().getEmpNo().equals(testEmp.getEmpNo()) 
                                || s.getAttendDate().isBefore(startDate) 
                                || s.getAttendDate().isAfter(endDate));
        for (EmpAttendDailySummary s : allSummaries) {
            var staging = decideStagingRepository.findByDailySummarySummaryId(s.getSummaryId());
            if (!staging.isEmpty()) {
                decideStagingRepository.deleteAll(staging);
            }
        }
        summaryRepository.deleteAll(allSummaries);
    }

    private void printSummary(String scenario, LocalDate date) {
        System.out.println("\n--- SCENARIO: " + scenario + " ---");
        Optional<EmpAttendDailySummary> summaryOpt = summaryRepository.findByEmployeeEmpNoAndAttendDate(testEmp.getEmpNo(), date);
        if (summaryOpt.isPresent()) {
            EmpAttendDailySummary summary = summaryOpt.get();
            System.out.println("Date: " + summary.getAttendDate());
            System.out.println("Status: " + summary.getStatus());
            System.out.println("Has Shift: " + (summary.getShift() != null ? "Yes" : "No"));
            System.out.println("First IN: " + summary.getFirstInTime());
            System.out.println("Last OUT: " + summary.getLastOutTime());
            System.out.println("Late Entry: " + summary.getIsLateEntry());
            System.out.println("Early Exit: " + summary.getIsEarlyExit());
            System.out.println("Requires Action: " + summary.getRequiresAction());
            System.out.println("Action Type: " + summary.getActionType());
        } else {
            System.out.println("Date: " + date + " - NO SUMMARY FOUND (Expected ABSENT/WEEK_OFF without punches)");
        }
        System.out.println("---------------------------------------------------------");
    }

    private void punch(LocalDateTime time, String direction) {
        PunchRequest request = new PunchRequest();
        request.setEmpNo(testEmp.getEmpNo());
        request.setBranchId(1);
        request.setPunchTime(time);
        request.setPunchDirection(direction);
        attendanceService.recordPunch(request);
    }
    
    private void assignRoster(LocalDate date, MasterShift shift) {
        EmpShiftRoster roster = new EmpShiftRoster();
        roster.setEmployee(testEmp);
        roster.setEffectiveFrom(date);
        roster.setEffectiveTo(date);
        roster.setShift(shift);
        roster.setBranch(masterBranchRepository.findAll().stream().findFirst().orElse(null));
        roster.setCreatedBy("TEST");
        rosterRepository.save(roster);
    }

    @Test
    public void runAllScenarios() {
        String empNo = testEmp.getEmpNo();

        // 1. No shift assigned (Dynamic Shift Assignment - Night Shift)
        LocalDate date1 = LocalDate.of(2023, 1, 1); // No roster created
        LocalDateTime in1 = date1.atTime(21, 55);
        LocalDateTime out1 = date1.plusDays(1).atTime(6, 30); // LATE OUT crossing 06:00
        punch(in1, "IN");
        punch(out1, "OUT");
        printSummary("1. No Roster -> Dynamic Night Shift with Late OUT crossing boundary", date1);

        // 2. Shift assigned (Shift 1), Late IN and Early EXIT
        LocalDate date2 = LocalDate.of(2023, 1, 2);
        assignRoster(date2, shift1);
        // Shift 1 usually starts at 09:00, ends at 18:00
        LocalDateTime in2 = date2.atTime(10, 30); // Late
        LocalDateTime out2 = date2.atTime(16, 0); // Early
        punch(in2, "IN");
        punch(out2, "OUT");
        printSummary("2. Rostered Day Shift -> Late IN & Early EXIT", date2);

        // 3. Shift assigned (Shift 1), but worked on Night Shift (Shift 3)
        LocalDate date3 = LocalDate.of(2023, 1, 3);
        assignRoster(date3, shift1); // Assigned day shift
        LocalDateTime in3 = date3.atTime(22, 10); // Actually came for night shift
        LocalDateTime out3 = date3.plusDays(1).atTime(5, 45); 
        punch(in3, "IN");
        punch(out3, "OUT");
        printSummary("3. Rostered Day Shift -> Worked Night Shift (Dynamic Override)", date3);

        // 4. Worked on Weekend
        // Assuming 2023-01-08 is a Sunday (WEEK_OFF)
        LocalDate date4 = LocalDate.of(2023, 1, 8); 
        // No roster usually for week off, or it resolves to WEEK_OFF natively
        LocalDateTime in4 = date4.atTime(9, 0);
        LocalDateTime out4 = date4.atTime(18, 0);
        punch(in4, "IN");
        punch(out4, "OUT");
        printSummary("4. Worked on Weekend (Sunday)", date4);
        
        // 5. Early IN, Late OUT on assigned shift
        LocalDate date5 = LocalDate.of(2023, 1, 4);
        assignRoster(date5, shift1);
        LocalDateTime in5 = date5.atTime(7, 30); // Very early
        LocalDateTime out5 = date5.atTime(20, 0); // Very late
        punch(in5, "IN");
        punch(out5, "OUT");
        printSummary("5. Rostered Day Shift -> Early IN & Late OUT", date5);
    }
}
