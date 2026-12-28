package com.jeevantech.payroll.entity.tams;

import jakarta.persistence.*;
import lombok.*;

import java.time.ZonedDateTime;

/**
 * One face template read from a machine, kept in the format the machine sent it so it can be written
 * to another machine the same way. A face is usually several templates (index 0, 1, 2, ...).
 */
@Entity
@Table(name = "device_face")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DeviceFace {

    /** Sent as a FACE line (older face machines). */
    public static final String FORMAT_FACE = "FACE";
    /** Sent as a BIODATA line with a face type (2 = face, 9 = visible-light face). */
    public static final String FORMAT_BIODATA = "BIODATA";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "face_id")
    private Long faceId;

    @Column(name = "device_id", nullable = false)
    private Long deviceId;

    @Column(name = "pin", nullable = false, length = 50)
    private String pin;

    @Column(name = "template_format", nullable = false, length = 10)
    private String templateFormat;

    /** The BIODATA type; 0 for FACE lines. */
    @Column(name = "bio_type", nullable = false)
    @Builder.Default
    private Integer bioType = 0;

    @Column(name = "face_no", nullable = false)
    @Builder.Default
    private Integer faceNo = 0;

    @Column(name = "face_index", nullable = false)
    private Integer faceIndex;

    @Column(name = "template", nullable = false, columnDefinition = "TEXT")
    private String template;

    @Column(name = "template_size")
    private Integer templateSize;

    @Column(name = "valid_flag")
    private Integer validFlag;

    @Column(name = "major_ver", length = 10)
    private String majorVer;

    @Column(name = "minor_ver", length = 10)
    private String minorVer;

    @Column(name = "copied_from_device_id")
    private Long copiedFromDeviceId;

    @Column(name = "received_at", nullable = false)
    @Builder.Default
    private ZonedDateTime receivedAt = ZonedDateTime.now();
}
