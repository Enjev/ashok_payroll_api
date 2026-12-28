package com.jeevantech.payroll.entity.tams;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.time.ZonedDateTime;

/**
 * One punch exactly as a machine pushed it. Stored before any payroll logic runs, so a fault while
 * turning it into attendance can never lose it; the row is simply processed again.
 */
@Entity
@Table(name = "device_punch_inbox")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DevicePunchInbox {

    public static final String PENDING = "PENDING";
    public static final String PROCESSED = "PROCESSED";
    public static final String DUPLICATE = "DUPLICATE";
    public static final String UNMATCHED = "UNMATCHED";
    public static final String REVIEW = "REVIEW";
    public static final String ERROR = "ERROR";
    /** Start of the message on a punch held because it came from an address other than the approved one. */
    public static final String UNKNOWN_ADDRESS_PREFIX = "Sent from an unrecognised address";

    /** Older than the machine's "count from" date: stored, never counted. */
    public static final String SKIPPED = "SKIPPED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "inbox_id")
    private Long inboxId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "device_id", nullable = false)
    private AttendanceDevice device;

    @Column(name = "pin", nullable = false, length = 50)
    private String pin;

    /** As the machine wrote it, in the machine's own time zone. Part of the uniqueness key. */
    @Column(name = "device_time", nullable = false)
    private LocalDateTime deviceTime;

    /** The same moment in the server's time zone; this is the time attendance uses. */
    @Column(name = "punch_time", nullable = false)
    private LocalDateTime punchTime;

    @Column(name = "status_code", length = 10)
    private String statusCode;

    @Column(name = "verify_code", length = 10)
    private String verifyCode;

    @Column(name = "work_code", length = 20)
    private String workCode;

    @Column(name = "raw_line", nullable = false, length = 500)
    private String rawLine;

    @Column(name = "source_ip", length = 64)
    private String sourceIp;

    @Column(name = "received_at", nullable = false, insertable = false, updatable = false)
    private ZonedDateTime receivedAt;

    @Column(name = "processing_status", nullable = false, length = 20)
    @Builder.Default
    private String processingStatus = PENDING;

    @Column(name = "attempts", nullable = false)
    @Builder.Default
    private Integer attempts = 0;

    /** After a system failure, when to try again; empty means straight away. */
    @Column(name = "next_attempt_at")
    private ZonedDateTime nextAttemptAt;

    @Column(name = "processed_at")
    private ZonedDateTime processedAt;

    @Column(name = "punch_id")
    private Long punchId;

    @Column(name = "message", length = 500)
    private String message;
}
