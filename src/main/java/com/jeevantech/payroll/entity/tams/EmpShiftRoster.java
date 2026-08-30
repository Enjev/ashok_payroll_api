package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterShift;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

@Entity
@Table(name = "emp_shift_roster",
       indexes = {
           @Index(name = "idx_roster_emp", columnList = "emp_no"),
           @Index(name = "idx_roster_shift", columnList = "shift_id"),
           @Index(name = "idx_roster_branch", columnList = "branch_id"),
           @Index(name = "idx_roster_dates", columnList = "effective_from, effective_to")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpShiftRoster extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "roster_id")
    private Integer rosterId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false)
    private EmpMaster employee;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shift_id", nullable = false)
    private MasterShift shift;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id", nullable = false)
    private MasterBranch branch;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    /**
     * MANUAL when HR assigned this row, ROTATION when the shift rotation job wrote it.
     * Provenance only — it does not exempt a row from rotation. Rotation moves every unlocked
     * employee whose shift is in the loop regardless of how the row got there, which is what lets a
     * new joiner placed on a shift by hand join the rotation instead of being frozen on it forever.
     * {@link #isLocked} is the way to pin an assignment.
     */
    @Column(name = "source", nullable = false, length = 16)
    @Builder.Default
    private String source = SOURCE_MANUAL;

    /**
     * Pins the employee to this shift. The rotation job skips a locked row, which is how a
     * supervisor stays on days while the rest of their team keeps rotating.
     */
    @Column(name = "is_locked", nullable = false)
    @Builder.Default
    private Boolean isLocked = false;

    public static final String SOURCE_MANUAL   = "MANUAL";
    public static final String SOURCE_ROTATION = "ROTATION";
}

