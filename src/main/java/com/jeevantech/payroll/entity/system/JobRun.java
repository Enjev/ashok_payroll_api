package com.jeevantech.payroll.entity.system;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "sys_job_run")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class JobRun extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_type", nullable = false, length = 50)
    private String jobType;

    @Column(name = "period", nullable = false, length = 64)
    private String period;

    @Column(name = "status", nullable = false, length = 20)
    private String status; // RUNNING, COMPLETED, FAILED

    @Column(name = "trigger_type", nullable = false, length = 20)
    private String triggerType; // CRON, MANUAL

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "triggered_by", referencedColumnName = "emp_no")
    private EmpMaster triggeredBy;

    @Column(name = "triggered_by_support", length = 200)
    private String triggeredBySupport;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "employees_total")
    @Builder.Default
    private Integer employeesTotal = 0;

    @Column(name = "employees_ok")
    @Builder.Default
    private Integer employeesOk = 0;

    @Column(name = "employees_failed")
    @Builder.Default
    private Integer employeesFailed = 0;

    @Column(name = "employees_skipped")
    @Builder.Default
    private Integer employeesSkipped = 0;

    @Column(name = "remarks", columnDefinition = "TEXT")
    private String remarks;

    /**
     * Object key of the artifact this run produced — the zip of generated PDFs, for a
     * bulk report export. Null for job types that produce no downloadable result.
     */
    @Column(name = "result_storage_key", length = 500)
    private String resultStorageKey;
}
