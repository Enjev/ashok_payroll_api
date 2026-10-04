package com.jeevantech.payroll.dto.response.employee;

import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

/**
 * DTO for the Work Validation Report.
 *
 * This report cross-checks attendance (punch in/out) against machine
 * assignment records to determine who actually worked vs who just showed up.
 *
 * Assignment Status values:
 *  - "Worked"                   : PRESENT + machine assigned + performance logged
 *  - "Present - No Assignment"  : PRESENT but no machine assignment for that day
 *  - "Assigned - Absent"        : Machine assigned but employee never punched in
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkValidationResponse {

    // ── Employee Identity ──────────────────────────────────────────────────────
    private String empNo;
    private String empName;

    // ── Date / Shift ───────────────────────────────────────────────────────────
    private String attendDate;
    private String shiftName;

    // ── Attendance Data (from emp_attend_daily_summary) ────────────────────────
    /** Status values: PRESENT, HALF_DAY, ABSENT, WEEK_OFF, HOLIDAY, LEAVE */
    private String attendanceStatus;
    private String firstInTime;
    private String lastOutTime;
    private String workHours;

    // ── Machine Assignment Data (from emp_machine_assignment) ──────────────────
    private String allocatedMachines;
    private Integer workGradeId;
    private String workGrade;
    private String performance;
    private String efficiencyText;
    private String loggedHours;

    // ── Task Work (from emp_task_assignment); empty for machine rows ───────────
    /** "MACHINE" or "TASK" — which kind of work the row's allocation is. */
    private String workType;
    private String taskNames;
    /** The team's rating, and this person's own (the team's unless the supervisor changed it), out of 10. */
    private String taskTeamRating;
    private String taskRating;
    private String taskEfficiency;

    // ── Cross-Check Status ─────────────────────────────────────────────────────
    /**
     * Derived status combining attendance + machine assignment:
     *  "Worked" | "Present - No Assignment" | "Assigned - Absent"
     */
    private String assignmentStatus;

    // ── Employee Profile (for grouping & filtering) ────────────────────────────
    private String division;
    private Integer divisionId;
    private String department;
    private Integer departmentId;
    private String categoryName;
    private Integer shiftId;
    private Integer branchId;
    private String branchName;
}
