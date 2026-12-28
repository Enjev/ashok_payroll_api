package com.jeevantech.payroll.entity.tams;

import jakarta.persistence.*;
import lombok.*;

import java.time.ZonedDateTime;

/**
 * One person to copy, with every detail and fingerprint, from one biometric machine to another.
 * It waits while the source machine sends the person's fingerprints, then the person and each finger
 * are queued for the target machine.
 */
@Entity
@Table(name = "device_person_copy")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DevicePersonCopy {

    /** Waiting for the source machine to send the person's details and fingerprints. */
    public static final String WAITING = "WAITING";
    /** The person and their fingers are queued for the target machine. */
    public static final String RELEASED = "RELEASED";
    /** Gave up: the source machine never answered, or the person was no longer on it. */
    public static final String FAILED = "FAILED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "copy_id")
    private Long copyId;

    @Column(name = "source_device_id", nullable = false)
    private Long sourceDeviceId;

    @Column(name = "target_device_id", nullable = false)
    private Long targetDeviceId;

    @Column(name = "pin", nullable = false, length = 50)
    private String pin;

    /** Give the person the same admin level on the target as on the source. */
    @Column(name = "copy_admin", nullable = false)
    @Builder.Default
    private Boolean copyAdmin = true;

    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private String status = WAITING;

    @Column(name = "fingerprints_sent")
    private Integer fingerprintsSent;

    /** Why fingerprints were not copied, when they were not. */
    @Column(name = "fingerprints_note", length = 300)
    private String fingerprintsNote;

    @Column(name = "faces_sent")
    private Integer facesSent;

    /** Why faces were not copied, when they were not. */
    @Column(name = "faces_note", length = 300)
    private String facesNote;

    @Column(name = "problem", length = 300)
    private String problem;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    @Builder.Default
    private ZonedDateTime createdAt = ZonedDateTime.now();

    @Column(name = "released_at")
    private ZonedDateTime releasedAt;
}
