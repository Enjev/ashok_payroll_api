package com.jeevantech.payroll.entity.employee;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalTime;

/**
 * One person's stint on a task team: when they joined, when they left (null while still active),
 * their own rating and the task hours that stint added up to. {@code shiftWorkingHours} is the shift
 * they were scheduled for, kept apart from task hours. A person who leaves and rejoins has two rows.
 */
@Entity
@Table(name = "emp_task_assignment_members")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmpTaskAssignmentMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "emp_no", nullable = false, length = 50)
    private String empNo;

    @Column(name = "joined_at", nullable = false)
    private LocalTime joinedAt;

    @Column(name = "left_at")
    private LocalTime leftAt;

    @Column(name = "rating", precision = 3, scale = 1)
    private BigDecimal rating;

    @Column(name = "task_hours", precision = 5, scale = 2)
    private BigDecimal taskHours;

    @Column(name = "shift_working_hours", precision = 5, scale = 2)
    private BigDecimal shiftWorkingHours;

    public boolean isActive() {
        return leftAt == null;
    }
}
