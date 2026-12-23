package com.jeevantech.payroll.entity.tams;

import jakarta.persistence.*;
import lombok.*;

import java.time.ZonedDateTime;

/** A thin sample of when a machine called us, kept for the online/offline picture. */
@Entity
@Table(name = "device_heartbeat")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DeviceHeartbeat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "heartbeat_id")
    private Long heartbeatId;

    @Column(name = "device_id", nullable = false)
    private Long deviceId;

    @Column(name = "received_at", nullable = false)
    @Builder.Default
    private ZonedDateTime receivedAt = ZonedDateTime.now();

    @Column(name = "source_ip", length = 64)
    private String sourceIp;

    @Column(name = "drift_seconds")
    private Integer driftSeconds;
}
