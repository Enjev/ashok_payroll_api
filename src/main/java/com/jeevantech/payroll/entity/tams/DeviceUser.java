package com.jeevantech.payroll.entity.tams;

import jakarta.persistence.*;
import lombok.*;

import java.time.ZonedDateTime;

/** Someone a biometric machine says is enrolled on it. The machine ID (pin) is the employee number. */
@Entity
@Table(name = "device_user")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DeviceUser {

    /** Reported by the machine itself. */
    public static final String FROM_MACHINE = "MACHINE";
    /** Added by us through the control page, and confirmed by the machine. */
    public static final String SENT = "SENT";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "device_user_id")
    private Long deviceUserId;

    @Column(name = "device_id", nullable = false)
    private Long deviceId;

    @Column(name = "pin", nullable = false, length = 50)
    private String pin;

    @Column(name = "name", length = 100)
    private String name;

    /** 0 = normal user; anything higher is an administrator or enroller on the machine. */
    @Column(name = "privilege")
    private Integer privilege;

    @Column(name = "card", length = 30)
    private String card;

    /** The password the machine reported, kept only so it can be copied to other machines. Never sent to the browser. */
    @Column(name = "password", length = 20)
    private String password;

    @Column(name = "has_password", nullable = false)
    @Builder.Default
    private Boolean hasPassword = false;

    @Column(name = "source", nullable = false, length = 20)
    @Builder.Default
    private String source = FROM_MACHINE;

    @Column(name = "last_seen_at", nullable = false)
    @Builder.Default
    private ZonedDateTime lastSeenAt = ZonedDateTime.now();
}
