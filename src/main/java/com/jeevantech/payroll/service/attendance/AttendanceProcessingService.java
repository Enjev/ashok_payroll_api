package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.tams.EmpLeaveRequest;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * Batch and hook-driven attendance processing for all active employees.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceProcessingService {

    private final EmpMasterRepository empMasterRepository;
    private final AttendanceService attendanceService;

    /**
     * @return number of employees successfully processed
     */
    @Transactional
    public int processAllActiveEmployeesForDate(LocalDate date) {
        int ok = 0;
        for (var employee : empMasterRepository.findByStatus("ACTIVE")) {
            if (processEmployeeDateQuiet(employee.getEmpNo(), date)) {
                ok++;
            }
        }
        log.info("Daily attendance batch for {}: {} employees processed", date, ok);
        return ok;
    }

    @Transactional
    public void processDateRange(LocalDate startDate, LocalDate endDate) {
        LocalDate d = startDate;
        while (!d.isAfter(endDate)) {
            processAllActiveEmployeesForDate(d);
            d = d.plusDays(1);
        }
    }

    @Transactional
    public boolean processEmployeeDateQuiet(String empNo, LocalDate date) {
        try {
            attendanceService.refreshDailyAttendance(empNo, date);
            return true;
        } catch (Exception ex) {
            log.debug("Skip attendance for {} on {}: {}", empNo, date, ex.getMessage());
            return false;
        }
    }

    @Transactional
    public void syncApprovedLeaveToAttendance(EmpLeaveRequest leaveRequest) {
        String empNo = leaveRequest.getEmployee().getEmpNo();
        LocalDate d = leaveRequest.getFromDate();
        while (!d.isAfter(leaveRequest.getToDate())) {
            processEmployeeDateQuiet(empNo, d);
            d = d.plusDays(1);
        }
    }
}
