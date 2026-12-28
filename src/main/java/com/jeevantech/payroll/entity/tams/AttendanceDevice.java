package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterBranch;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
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

    /** Null for a machine that dials in: it has no kiosk login. */
    @Column(name = "password_hash", length = 255)
    private String passwordHash;

    /** Null for a machine that dials in: it has no kiosk exit PIN. */
    @Column(name = "pin_hash", length = 255)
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

    // ── Machines that connect to us (eSSL / ZKTeco push) ─────────────────────────────────────

    /** DISCOVERED, APPROVED, SUSPENDED, REJECTED or ARCHIVED. See {@link Status}. */
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private String status = Status.APPROVED;

    /** KIOSK (Android face kiosk) or ESSL (terminal that pushes punches to us). */
    @Column(name = "device_kind", nullable = false, length = 20)
    @Builder.Default
    private String deviceKind = Kind.KIOSK;

    @Column(name = "model", length = 100)
    private String model;

    @Column(name = "firmware", length = 100)
    private String firmware;

    /** Zone the machine's own clock is set to; its punch times are converted from it. */
    @Column(name = "device_timezone", nullable = false, length = 60)
    @Builder.Default
    private String deviceTimezone = "Asia/Kolkata";

    @Column(name = "first_seen_at")
    private ZonedDateTime firstSeenAt;

    @Column(name = "first_seen_ip", length = 64)
    private String firstSeenIp;

    @Column(name = "last_seen_at")
    private ZonedDateTime lastSeenAt;

    @Column(name = "last_seen_ip", length = 64)
    private String lastSeenIp;

    /** The public IP the machine had when it was approved; a different last_seen_ip is flagged. */
    @Column(name = "known_ip", length = 64)
    private String knownIp;

    @Column(name = "last_punch_at")
    private LocalDateTime lastPunchAt;

    @Column(name = "clock_drift_seconds")
    private Integer clockDriftSeconds;

    @Column(name = "user_count")
    private Integer userCount;

    @Column(name = "log_count")
    private Integer logCount;

    /** What the machine reports holding, and which fingerprint and face system it uses. */
    @Column(name = "fingerprint_count")
    private Integer fingerprintCount;

    @Column(name = "face_count")
    private Integer faceCount;

    @Column(name = "fingerprint_algorithm", length = 20)
    private String fingerprintAlgorithm;

    /** Faces only work between machines with the same face system. */
    @Column(name = "face_algorithm", length = 20)
    private String faceAlgorithm;

    @Column(name = "approved_by", length = 100)
    private String approvedBy;

    @Column(name = "approved_at")
    private ZonedDateTime approvedAt;

    @Column(name = "status_reason", length = 255)
    private String statusReason;

    /** While false the machine's punches are stored in the inbox but never become attendance. */
    @Column(name = "push_processing_enabled", nullable = false)
    @Builder.Default
    private Boolean pushProcessingEnabled = false;

    /** Punches before this date are stored but never counted. Required while processing is on. */
    @Column(name = "push_count_from")
    private java.time.LocalDate pushCountFrom;

    /** True once an "offline" alert has been raised, so it is raised once per outage. */
    @Column(name = "offline_alerted", nullable = false)
    @Builder.Default
    private Boolean offlineAlerted = false;

    public static final class Status {
        public static final String DISCOVERED = "DISCOVERED";
        public static final String APPROVED = "APPROVED";
        public static final String SUSPENDED = "SUSPENDED";
        public static final String REJECTED = "REJECTED";
        public static final String ARCHIVED = "ARCHIVED";

        private Status() {
        }
    }

    public static final class Kind {
        public static final String KIOSK = "KIOSK";
        public static final String ESSL = "ESSL";

        private Kind() {
        }
    }

    /** A machine whose punches we keep: approved, or suspended (held until resumed). */
    public boolean acceptsPunches() {
        return Status.APPROVED.equals(status) || Status.SUSPENDED.equals(status);
    }
}
