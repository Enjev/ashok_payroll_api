package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.envers.Audited;
import org.hibernate.envers.NotAudited;
import org.hibernate.envers.RelationTargetAuditMode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Employee job detail entity with audit trail.
 * Changes are tracked in emp_job_detail_aud table.
 */
@Entity
@Table(name = "emp_job_detail",
       indexes = {
           @Index(name = "idx_job_emp_no", columnList = "emp_no"),
           @Index(name = "idx_job_branch", columnList = "branch_id"),
           @Index(name = "idx_job_department", columnList = "department_fk"),
           @Index(name = "idx_job_reports_to", columnList = "reports_no")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Audited
public class EmpJobDetail extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @NotAudited
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false, unique = true)
    private EmpMaster employee;

    @NotAudited
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id", referencedColumnName = "branch_id")
    private MasterBranch branch;

    @Column(name = "date_of_joining", nullable = true)
    private LocalDate dateOfJoining;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_fk", referencedColumnName = "lookup_id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterCommonLookup category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "division_fk", referencedColumnName = "lookup_id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterCommonLookup division;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_fk", referencedColumnName = "lookup_id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterCommonLookup department;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "designation_fk", referencedColumnName = "lookup_id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterCommonLookup designation;

    @OneToMany(mappedBy = "jobDetail", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("priority ASC")
    private List<EmpReportingManager> reportingManagers;


    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "salary_category_fk")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterSalaryCategory salaryCategory;

    /**
     * Week-off pattern for this employee, stored as a reference to master_common_lookup
     * with category_code = 'WEEK_OFF'.
     * Example lookupValues: "SUNDAY", "SATURDAY,SUNDAY".
     * The attendance service reads lookupValue and applies comma-split matching.
     */
    @Column(name = "week_off_day")
    @Audited
    private String weekOffDay;

   

 @Column(name = "ctc", precision = 15, scale = 2)
    private BigDecimal ctc;

    @Column(name = "basic_salary", precision = 15, scale = 2)
    private BigDecimal basicSalary;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "accommodation_fk", referencedColumnName = "lookup_id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterCommonLookup accommodation;
}