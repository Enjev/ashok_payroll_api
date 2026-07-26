package com.jeevantech.payroll.entity.salary;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Employee Allowance & Deduction Assignment (Batch Model)
 * 
 * Represents assignment of allowances/deductions to employees using batch grouping.
 * Multiple employees can be assigned together with same assign_id, allowing
 * bulk operations on employee groups.
 * 
 * Key Fields:
 * - assign_id: Groups multiple employees into one assignment batch
 * - variable_id: Reference to master_variable table (allowance/deduction type)
 * - variable_type: ALLOWANCE or DEDUCTION
 * - variable_name: Human-readable name (e.g., "House Rent Allowance", "Manager Bonus")
 * - amount: Amount to be applied (can override variable default)
 * 
 * Unique Constraint: (assign_id, emp_no) - ensures one assignment per employee per batch
 */
@Entity
@Table(name = "emp_allowance_deduction",
        indexes = {
                @Index(name = "idx_emp_allowance_deduction_assign_id", columnList = "assign_id"),
                @Index(name = "idx_emp_allowance_deduction_emp_no", columnList = "emp_no"),
                @Index(name = "idx_emp_allowance_deduction_variable_id", columnList = "variable_id"),
                @Index(name = "idx_emp_allowance_deduction_status", columnList = "status"),
                @Index(name = "idx_emp_allowance_deduction_eff_date", columnList = "effective_from_date")
        },
        uniqueConstraints = @UniqueConstraint(name = "uk_emp_assign_mapping", columnNames = {"assign_id", "emp_no"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpAllowanceDeduction extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Batch assignment ID - groups multiple employees assigned together.
     * Multiple employees can share the same assign_id.
     */
    @Column(name = "assign_id", nullable = false)
    private Integer assignId;

    /**
     * Employee reference
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no")
    private EmpMaster employee;

    /**
     * Reference to master_variable table
     * Contains allowance/deduction definition and default amount
     */
    @Column(name = "variable_id", nullable = false)
    private Integer variableId;

    /**
     * Type of variable: ALLOWANCE or DEDUCTION
     */
    @Column(name = "variable_type", nullable = false, length = 20)
    private String variableType;

    /**
     * Human-readable name of the variable (for display and reference)
     * Examples: "House Rent Allowance", "Manager Bonus", "Professional Tax"
     * Stored from master_variable.name or assigned directly
     */
    @Column(name = "variable_name", length = 100)
    private String variableName;

    /**
     * Amount to apply for this employee
     * Can override the master_variable default amount
     */
    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    /**
     * When this assignment becomes effective
     */
    @Column(name = "effective_from_date", nullable = false)
    private LocalDate effectiveFromDate;

    /**
     * The specific month this variable applies to (e.g., "2023-10")
     */
    @Column(name = "pay_month", length = 7)
    private String payMonth;

    /**

     * Assignment status: ACTIVE or INACTIVE
     */
    @Column(name = "status", nullable = false, length = 20)
    private String status;
}
