package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;
import lombok.AllArgsConstructor;
import org.hibernate.annotations.BatchSize;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * One team doing one or more tasks on one date. Unlike {@link EmpMachineAssignment} (one employee,
 * one machine job for the shift) this is a group record: the members, ratings and times live here.
 */
@EqualsAndHashCode(callSuper = true, exclude = {"taskIds", "machineIds", "members"})
@ToString(exclude = {"taskIds", "machineIds", "members"})
@Data
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "emp_task_assignment")
public class EmpTaskAssignment extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "assignment_date", nullable = false)
    private LocalDate assignmentDate;

    @Column(name = "division_id")
    private Long divisionId;

    @Column(name = "department_id")
    private Long departmentId;

    @Column(name = "estimated_hours", nullable = false, precision = 5, scale = 2)
    private BigDecimal estimatedHours;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time")
    private LocalTime endTime;

    @Column(name = "worked_hours", precision = 5, scale = 2)
    private BigDecimal workedHours;

    @Column(name = "team_rating", precision = 3, scale = 1)
    private BigDecimal teamRating;

    @Column(name = "remarks", length = 500)
    private String remarks;

    /** STARTED until the task is completed, then COMPLETED. */
    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Builder.Default
    @ElementCollection
    @BatchSize(size = 50)
    @CollectionTable(name = "emp_task_assignment_tasks", joinColumns = @JoinColumn(name = "assignment_id"))
    @Column(name = "task_id")
    private Set<Integer> taskIds = new LinkedHashSet<>();

    @Builder.Default
    @ElementCollection
    @BatchSize(size = 50)
    @CollectionTable(name = "emp_task_assignment_machines", joinColumns = @JoinColumn(name = "assignment_id"))
    @Column(name = "machine_id")
    private Set<Integer> machineIds = new LinkedHashSet<>();

    /** Every stint on this team, active or finished; see {@link EmpTaskAssignmentMember}. */
    @Builder.Default
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 50)
    @JoinColumn(name = "assignment_id", nullable = false)
    @OrderBy("joinedAt ASC, id ASC")
    private List<EmpTaskAssignmentMember> members = new ArrayList<>();
}
