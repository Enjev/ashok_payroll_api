package com.jeevantech.payroll.entity.tams;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

@Entity
@Table(name = "attendance_device_logs",
       indexes = {
           @Index(name = "idx_device_logs_device", columnList = "device_id"),
           @Index(name = "idx_device_logs_event_type", columnList = "event_type"),
           @Index(name = "idx_device_logs_created", columnList = "created_date_time")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AttendanceDeviceLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "log_id")
    private Long logId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "device_id", nullable = false)
    private AttendanceDevice device;

    @Column(name = "event_type", nullable = false, length = 50)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "event_data", columnDefinition = "jsonb")
    private String eventData;

    @Column(name = "created_date_time")
    @Builder.Default
    private LocalDateTime createdDateTime = LocalDateTime.now();
}
