package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** An in-punch employee who can still be put on a task team for the date. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaskEmployeeOptionResponse {
    private String empNo;
    private String empName;
    private String division;
    private String department;
    private String designationName;
    private Integer shiftId;
    private String shiftName;
    private String punchInTime;
    /** Scheduled working hours of the employee's shift; null when the shift is unknown. */
    private BigDecimal shiftWorkingHours;
    /** Hours this person has already spent on tasks today (finished stints). */
    private BigDecimal taskHoursToday;
    /** Shift hours not yet used by tasks; null when the shift is unknown. */
    private BigDecimal remainingShiftHours;
}
