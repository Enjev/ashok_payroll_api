package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterWorkGrade;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.envers.Audited;
import org.hibernate.envers.RelationTargetAuditMode;

import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.Set;
import java.util.HashSet;

@Audited
@Entity
@Table(name = "emp_grade_assignment")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpWorkGradeAssignment extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no", nullable = false)
    private EmpMaster employee;

    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "work_grade_id", referencedColumnName = "work_grade_id", nullable = false)
    private MasterWorkGrade workGrade;

    @Column(name = "effective_date", nullable = false)
    private LocalDate effectiveDate;

    @Column(name = "status", length = 50)
    @Builder.Default
    private String status = "ACTIVE";

    @Column(name = "skill", length = 50)
    private String skill;

    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    @org.hibernate.annotations.BatchSize(size = 100)
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
        name = "emp_grade_assignment_additional_grades",
        joinColumns = @JoinColumn(name = "assignment_id"),
        inverseJoinColumns = @JoinColumn(name = "work_grade_id")
    )
    private Set<MasterWorkGrade> additionalWorkGrades = new HashSet<>();

    @Column(name = "increment_salary", precision = 15, scale = 2)
    private BigDecimal incrementSalary;

    @Column(name = "total_salary", precision = 15, scale = 2)
    private BigDecimal totalSalary;
}
