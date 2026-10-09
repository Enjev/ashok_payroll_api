package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterMachine;
import com.jeevantech.payroll.entity.master.MasterShift;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import java.time.LocalDate;
import java.util.List;
import com.jeevantech.payroll.util.IntegerListConverter;

@EqualsAndHashCode(callSuper = true)
@Data
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "emp_machine_assignment")
public class EmpMachineAssignment extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "emp_no", nullable = false, length = 50)
    private String empNo;

    @ElementCollection
    @CollectionTable(name = "emp_machine_assignment_machines", joinColumns = @JoinColumn(name = "assignment_id"))
    @Column(name = "machine_id")
    private List<Integer> machineIds;

    @Column(name = "shift_id")
    private Integer shiftId;

    @Column(name = "effective_from")
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    @Column(name = "work_grade_id")
    private Integer workGradeId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "work_grade_id", insertable = false, updatable = false)
    private com.jeevantech.payroll.entity.master.MasterWorkGrade workGrade;

    @Convert(converter = IntegerListConverter.class)
    @Column(name = "work_capacity_ids")
    private List<Integer> workCapacityIds;

    @Convert(converter = IntegerListConverter.class)
    @Column(name = "job_detail_ids")
    private List<Integer> jobDetailIds;

    @Column(name = "efficiency_text", length = 100)
    private String efficiencyText;

    @Column(name = "work_hours", length = 100)
    private String workHours;

    @Column(name = "performance", length = 100)
    private String performance;

    @Column(name = "remarks", length = 500)
    private String remarks;

    @Column(name = "status", length = 20)
    private String status;



    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shift_id", referencedColumnName = "id", insertable = false, updatable = false)
    private MasterShift shift;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no", insertable = false, updatable = false)
    private EmpMaster employee;
}