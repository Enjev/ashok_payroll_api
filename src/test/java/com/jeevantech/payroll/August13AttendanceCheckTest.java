package com.jeevantech.payroll;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.service.attendance.AttendanceService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

@SpringBootTest(properties = {
    "SPRING_DATASOURCE_URL=jdbc:postgresql://168.231.103.17:5433/ashok_payroll_prod",
    "SPRING_DATASOURCE_USERNAME=prod_admin",
    "SPRING_DATASOURCE_PASSWORD=KJNghkakj23423AD4fgkj",
    "APP_JWT_SECRET=404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970",
    "SPRING_MAIL_USERNAME=hrjeevantechtest@gmail.com",
    "APP_STORAGE_ENDPOINT=http://s3-dimh04yx1tgaoa25d6lt8y8v.66.116.235.77.sslip.io",
    "APP_STORAGE_ACCESS_KEY=AAAKHAWAY8SDRLGAU9DR",
    "APP_STORAGE_SECRET_KEY=MKfAtxjExmP0/XV/JSg167zEou33oeJRmPi3ryiR",
    "APP_STORAGE_PUBLIC_URL_PREFIX=http://s3-dimh04yx1tgaoa25d6lt8y8v.66.116.235.77.sslip.io/payrollbeta"
})
@ActiveProfiles("dev")
public class August13AttendanceCheckTest {

    @Autowired
    private AttendanceService attendanceService;

    @Autowired
    private EmpMasterRepository empMasterRepository;

    @Autowired
    private EmpAttendDailySummaryRepository dailySummaryRepository;

    @Test
    void testProcessAugust13() {
        int[] years = {2024, 2025, 2026};

        List<EmpMaster> allEmployees = empMasterRepository.findAll();
        List<EmpMaster> activeEmployees = allEmployees.stream()
                .filter(e -> "ACTIVE".equalsIgnoreCase(e.getStatus()) || e.getStatus() == null)
                .collect(Collectors.toList());

        System.out.println("===============================================================================");
        System.out.println("ACTIVE EMPLOYEES COUNT: " + activeEmployees.size());
        System.out.println("===============================================================================");

        for (int y : years) {
            LocalDate testDate = LocalDate.of(y, 8, 13);
            System.out.println("\n>>> EVALUATING DATE: " + testDate + " <<<");
            int withPunches = 0;

            for (EmpMaster emp : activeEmployees) {
                try {
                    attendanceService.refreshDailyAttendance(emp.getEmpNo(), testDate);

                    var summaryOpt = dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(emp.getEmpNo(), testDate);
                    if (summaryOpt.isPresent()) {
                        EmpAttendDailySummary s = summaryOpt.get();
                        if (s.getFirstInTime() != null || s.getLastOutTime() != null) {
                            withPunches++;
                            System.out.printf("EMP: %-8s | Name: %-20s | Shift: %-8s | 1st IN: %-8s | Last OUT: %-8s | Hrs: %-5s | OT: %-3s min | Status: %-10s | Decide Req: %s%n",
                                    emp.getEmpNo(),
                                    emp.getEmpName(),
                                    (s.getShift() != null ? s.getShift().getShiftCode() : "N/A"),
                                    (s.getFirstInTime() != null ? s.getFirstInTime().toString() : "MISSING"),
                                    (s.getLastOutTime() != null ? s.getLastOutTime().toString() : "MISSING"),
                                    (s.getTotalWorkHours() != null ? s.getTotalWorkHours().toString() : "0"),
                                    (s.getOvertimeMins() != null ? s.getOvertimeMins() : 0),
                                    s.getStatus(),
                                    s.getRequiresAction()
                            );
                        }
                    }
                } catch (Exception e) {
                    // ignore
                }
            }
            System.out.println("-> Date " + testDate + ": Found " + withPunches + " employees with recorded punches/summaries.");
        }
        System.out.println("===============================================================================");
    }
}
