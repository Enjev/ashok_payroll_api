package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.entity.employee.EmpMachineAssignment;
import com.jeevantech.payroll.entity.employee.EmpTaskAssignmentMember;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.repository.employee.EmpMachineAssignmentRepository;
import com.jeevantech.payroll.repository.employee.EmpTaskAssignmentRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpShiftRosterRepository;
import com.jeevantech.payroll.service.attendance.OvertimeEligibilityPolicy;
import com.jeevantech.payroll.service.attendance.OvertimeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Objects;

/**
 * Extra for work beyond shift hours: a person's task and machine hours on a date, less their shift.
 * {@value #MINIMUM_MINUTES} minutes or more raises a request that waits for approval. Call
 * {@link #sync} whenever recorded work changes; it raises, updates or withdraws the one request of
 * that employee-day. Staff and Trainees earn no extra, so none is raised for them.
 */
@Service
@RequiredArgsConstructor
public class WorkExtraService {

    static final int MINIMUM_MINUTES = 15;

    private final EmpTaskAssignmentRepository taskRepository;
    private final EmpMachineAssignmentRepository machineRepository;
    private final EmpAttendDailySummaryRepository dailySummaryRepository;
    private final EmpShiftRosterRepository shiftRosterRepository;
    private final OvertimeEligibilityPolicy overtimeEligibility;
    private final OvertimeService overtimeService;

    @Transactional
    public void sync(String empNo, LocalDate date) {
        if (empNo == null || date == null) return;

        List<EmpTaskAssignmentMember> stints = taskRepository.findStintsOnDate(date, List.of(empNo));
        List<EmpMachineAssignment> machineJobs =
                machineRepository.findByEmpNosAndAssignmentsBetween(List.of(empNo), date, date);

        BigDecimal hours = stints.stream().map(EmpTaskAssignmentMember::getTaskHours)
                .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        for (EmpMachineAssignment job : machineJobs) {
            // Entries typed before work hours had to be a number are not counted.
            BigDecimal jobHours = parseHours(job.getWorkHours());
            if (jobHours != null && jobHours.signum() > 0) hours = hours.add(jobHours);
        }

        MasterShift shift = shiftOf(empNo, date, machineJobs);
        Integer shiftMins = shift != null ? shiftMinutes(shift) : longestStintShift(stints);

        int extra = 0;
        if (shiftMins != null && shiftMins > 0 && overtimeEligibility.categoryOf(empNo).earnsOvertime()) {
            int over = hours.multiply(BigDecimal.valueOf(60)).setScale(0, RoundingMode.HALF_UP).intValue() - shiftMins;
            if (over >= MINIMUM_MINUTES) extra = over;
        }

        LocalTime from = shift != null && shift.getEndTime() != null ? shift.getEndTime() : LocalTime.MIDNIGHT;
        String reason = extra == 0 ? null : String.format(
                "Work beyond shift hours: %s h of task and machine work against a %s h shift.",
                hours.stripTrailingZeros().toPlainString(),
                BigDecimal.valueOf(shiftMins).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP)
                        .stripTrailingZeros().toPlainString());
        overtimeService.syncWorkExtra(empNo, date, extra, from, reason);
    }

    /** The work hours as a number, or null when blank or not a number. */
    static BigDecimal parseHours(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The shift of the attendance day, else of the machine job, else of the roster. */
    private MasterShift shiftOf(String empNo, LocalDate date, List<EmpMachineAssignment> machineJobs) {
        return dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(empNo, date)
                .map(EmpAttendDailySummary::getShift)
                .or(() -> machineJobs.stream().map(EmpMachineAssignment::getShift).filter(Objects::nonNull).findFirst())
                .or(() -> shiftRosterRepository.findCurrentRosterByEmployee(empNo, date).map(r -> r.getShift()))
                .orElse(null);
    }

    private static Integer longestStintShift(List<EmpTaskAssignmentMember> stints) {
        return stints.stream().map(EmpTaskAssignmentMember::getShiftWorkingHours).filter(Objects::nonNull)
                .max(BigDecimal::compareTo)
                .map(h -> h.multiply(BigDecimal.valueOf(60)).setScale(0, RoundingMode.HALF_UP).intValue())
                .orElse(null);
    }

    /** Working minutes of a shift: the configured duration, else end minus start less breaks. */
    private static int shiftMinutes(MasterShift s) {
        if (s.getWorkDurationMins() != null && s.getWorkDurationMins() > 0) return s.getWorkDurationMins();
        if (s.getStartTime() == null || s.getEndTime() == null) return 0;
        long mins = Duration.between(s.getStartTime(), s.getEndTime()).toMinutes();
        if (mins <= 0) mins += 24 * 60;
        if (s.getBreakDurationMins() != null) mins -= s.getBreakDurationMins();
        return (int) mins;
    }
}
