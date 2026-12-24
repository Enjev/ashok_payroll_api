package com.jeevantech.payroll.entity.tams;

import jakarta.persistence.*;
import lombok.*;

import java.time.ZonedDateTime;

/** A line a machine pushed that could not be read as a punch, kept exactly as received. */
@Entity
@Table(name = "device_rejected_line")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DeviceRejectedLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "line_id")
    private Long lineId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "device_id", nullable = false)
    private AttendanceDevice device;

    @Column(name = "raw_line", nullable = false, length = 500)
    private String rawLine;

    @Column(name = "source_ip", length = 64)
    private String sourceIp;

    @Column(name = "received_at", nullable = false, insertable = false, updatable = false)
    private ZonedDateTime receivedAt;

    @Column(name = "dismissed", nullable = false)
    private boolean dismissed;
}
