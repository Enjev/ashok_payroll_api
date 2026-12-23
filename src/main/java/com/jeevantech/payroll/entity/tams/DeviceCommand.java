package com.jeevantech.payroll.entity.tams;

import jakarta.persistence.*;
import lombok.*;

import java.time.ZonedDateTime;

/** A command waiting for a machine to collect on its next call. */
@Entity
@Table(name = "device_command")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DeviceCommand {

    public static final String QUEUED = "QUEUED";
    public static final String SENT = "SENT";
    public static final String DONE = "DONE";
    public static final String FAILED = "FAILED";
    public static final String CANCELLED = "CANCELLED";

    /** Ask the machine to upload its stored punches for a period again. */
    public static final String SYNC_LOGS = "SYNC_LOGS";
    public static final String REBOOT = "REBOOT";
    public static final String INFO = "INFO";
    public static final String CHECK = "CHECK";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "command_id")
    private Long commandId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "device_id", nullable = false)
    private AttendanceDevice device;

    @Column(name = "command_type", nullable = false, length = 30)
    private String commandType;

    @Column(name = "payload", length = 500)
    private String payload;

    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private String status = QUEUED;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    @Builder.Default
    private ZonedDateTime createdAt = ZonedDateTime.now();

    @Column(name = "sent_at")
    private ZonedDateTime sentAt;

    @Column(name = "completed_at")
    private ZonedDateTime completedAt;

    @Column(name = "result_code", length = 50)
    private String resultCode;

    @Column(name = "result_text", length = 500)
    private String resultText;
}
