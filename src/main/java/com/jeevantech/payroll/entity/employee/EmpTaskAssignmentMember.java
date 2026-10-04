package com.jeevantech.payroll.entity.employee;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** One person of a task team, with their own rating and the shift hours they were scheduled for. */
@Embeddable
@Data
@NoArgsConstructor
@AllArgsConstructor
public class EmpTaskAssignmentMember {

    @Column(name = "emp_no", nullable = false, length = 50)
    private String empNo;

    @Column(name = "rating", precision = 3, scale = 1)
    private BigDecimal rating;

    @Column(name = "shift_working_hours", precision = 5, scale = 2)
    private BigDecimal shiftWorkingHours;
}
