package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "emp_attend_raw_punch",
       indexes = {
           @Index(name = "idx_punch_emp", columnList = "emp_no"),
           @Index(name = "idx_punch_branch", columnList = "branch_id"),
           @Index(name = "idx_punch_time", columnList = "punch_time"),
           @Index(name = "idx_punch_summary", columnList = "summary_id")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpAttendRawPunch extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "punch_id")
    private Long punchId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false)
    private EmpMaster employee;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id", nullable = false)
    private MasterBranch branch;

    @Column(name = "punch_time", nullable = false)
    private LocalDateTime punchTime;

    @Column(name = "punch_direction", nullable = false, length = 10)
    private String punchDirection; // IN, OUT

    @Column(name = "device_id", length = 50)
    private String deviceId;

    @Column(name = "punch_location", length = 255)
    private String punchLocation;

    @Column(name = "is_early_punch", nullable = false)
    @Builder.Default
    private Boolean isEarlyPunch = false; // ✅ Flag for punches before shift start time

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "summary_id")
    private EmpAttendDailySummary dailySummary;
}

