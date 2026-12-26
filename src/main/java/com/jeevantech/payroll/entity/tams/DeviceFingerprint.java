package com.jeevantech.payroll.entity.tams;

import jakarta.persistence.*;
import lombok.*;

import java.time.ZonedDateTime;

/**
 * A fingerprint template read from a machine, kept so it can be copied to other machines.
 * The template is biometric data: it is never returned to the browser.
 */
@Entity
@Table(name = "device_fingerprint")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DeviceFingerprint {

    /** Sent by the machine as an FP / FINGERTMP line (older firmware). */
    public static final String FORMAT_FP = "FP";
    /** Sent by the machine as a BIODATA line (newer firmware). */
    public static final String FORMAT_BIODATA = "BIODATA";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "fingerprint_id")
    private Long fingerprintId;

    @Column(name = "device_id", nullable = false)
    private Long deviceId;

    @Column(name = "pin", nullable = false, length = 50)
    private String pin;

    /** Which finger, 0 to 9, as the machine numbers them. */
    @Column(name = "finger_index", nullable = false)
    private Integer fingerIndex;

    @Column(name = "template", nullable = false, columnDefinition = "TEXT")
    private String template;

    @Column(name = "template_size")
    private Integer templateSize;

    @Column(name = "valid_flag")
    private Integer validFlag;

    @Column(name = "template_format", nullable = false, length = 10)
    @Builder.Default
    private String templateFormat = FORMAT_FP;

    @Column(name = "major_ver", length = 10)
    private String majorVer;

    @Column(name = "minor_ver", length = 10)
    private String minorVer;

    /** Set when this row was written to the machine by a copy, rather than read from it. */
    @Column(name = "copied_from_device_id")
    private Long copiedFromDeviceId;

    @Column(name = "received_at", nullable = false)
    @Builder.Default
    private ZonedDateTime receivedAt = ZonedDateTime.now();
}
