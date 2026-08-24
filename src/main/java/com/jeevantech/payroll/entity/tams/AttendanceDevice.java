package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterBranch;
import jakarta.persistence.*;
import lombok.*;

import java.time.ZonedDateTime;

@Entity
@Table(name = "attendance_devices",
       indexes = {
           @Index(name = "idx_attendance_devices_username", columnList = "device_username"),
           @Index(name = "idx_attendance_devices_branch", columnList = "branch_id"),
           @Index(name = "idx_attendance_devices_active", columnList = "is_active"),
           @Index(name = "idx_attendance_devices_android", columnList = "android_device_id")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AttendanceDevice extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "device_id")
    private Long deviceId;

    @Column(name = "device_name", nullable = false, length = 100)
    private String deviceName;

    @Column(name = "location_id", length = 50)
    private String locationId;

    @Column(name = "device_username", nullable = false, unique = true, length = 100)
    private String deviceUsername;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "pin_hash", nullable = false, length = 255)
    private String pinHash;

    @Column(name = "android_device_id", length = 255)
    private String androidDeviceId;

    @Column(name = "device_no")
    private Integer deviceNo; // eSSL numeric machine ID (e.g. 6, 8, 9, 10, etc.)

    @Column(name = "device_type", length = 20)
    @Builder.Default
    private String deviceType = "IN_AND_OUT"; // IN, OUT, IN_AND_OUT

    @Column(name = "essl_serial", length = 100)
    private String esslSerial; // eSSL biometric device serial number for sync agent mapping

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id")
    private MasterBranch branch;

    @Column(name = "last_login_at")
    private ZonedDateTime lastLoginAt;
}
