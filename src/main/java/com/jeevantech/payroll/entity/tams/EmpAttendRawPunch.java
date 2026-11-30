package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterShift;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@EntityListeners(com.jeevantech.payroll.service.attendance.AttendanceWriteListener.class)
@Table(name = "emp_attend_raw_punch",
       indexes = {
           @Index(name = "idx_punch_emp", columnList = "emp_no"),
           @Index(name = "idx_punch_branch", columnList = "branch_id"),
           @Index(name = "idx_punch_time", columnList = "punch_time"),
           @Index(name = "idx_punch_summary", columnList = "summary_id"),
           @Index(name = "idx_punch_shift", columnList = "shift_id")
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

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shift_id")
    private MasterShift shift;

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
    private Boolean isEarlyPunch = false; // Flag for punches before shift start time

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "summary_id")
    private EmpAttendDailySummary dailySummary;

    @Column(name = "face_match_confidence", precision = 5, scale = 4)
    private BigDecimal faceMatchConfidence;

    @Column(name = "face_device_id", length = 100)
    private String faceDeviceId;

    @Column(name = "punch_source", length = 20)
    @Builder.Default
    private String punchSource = "MANUAL"; // MANUAL, FACE, DEVICE
}
