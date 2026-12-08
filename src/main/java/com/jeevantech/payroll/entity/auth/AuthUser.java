package com.jeevantech.payroll.entity.auth;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "auth_user",
       indexes = {
           @Index(name = "idx_auth_user_username", columnList = "username"),
           @Index(name = "idx_auth_user_emp_no", columnList = "emp_no"),
           @Index(name = "idx_auth_user_active", columnList = "is_active")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuthUser extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "user_id")
    private Integer userId;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", unique = true)
    private EmpMaster employee; // null for support accounts

    @Enumerated(EnumType.STRING)
    @Column(name = "user_type", nullable = false, length = 20)
    @Builder.Default
    private UserType userType = UserType.EMPLOYEE;

    @Enumerated(EnumType.STRING)
    @Column(name = "support_level", length = 20)
    private SupportLevel supportLevel;

    /** Support accounts only; an employee's name and email live on the employee record. */
    @Column(name = "full_name", length = 150)
    private String fullName;

    @Column(name = "email", length = 150)
    private String email;

    @Column(name = "username", nullable = false, unique = true, length = 50)
    private String username;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @Column(name = "can_login", nullable = false)
    @Builder.Default
    private Boolean canLogin = false;

    @Column(name = "last_login_at")
    private LocalDateTime lastLoginAt;

    @Column(name = "password_last_changed")
    private LocalDateTime passwordLastChanged;

    @Column(name = "force_pw_change")
    @Builder.Default
    private Boolean forcePwChange = true;

    /**
     * Session version counter — incremented on every new login.
     * The current value is embedded in the JWT at issuance.
     * On every request, the filter compares the JWT claim against this DB value.
     * A mismatch means the token was issued for a previous session → 401.
     */
    @Column(name = "session_version", nullable = false)
    @Builder.Default
    private Integer sessionVersion = 1;

    @Column(name = "is_logged_in", nullable = false)
    @Builder.Default
    private Boolean isLoggedIn = false;

    @Column(name = "last_active_at")
    private LocalDateTime lastActiveAt;

    @Column(name = "is_2fa_enabled", nullable = false)
    @Builder.Default
    private Boolean is2faEnabled = true;

    @Column(name = "failed_otp_attempts", nullable = false)
    @Builder.Default
    private Integer failedOtpAttempts = 0;

    @Column(name = "otp_lockout_until")
    private LocalDateTime otpLockoutUntil;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
        name = "auth_user_role",
        joinColumns = @JoinColumn(name = "user_id"),
        inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    @Builder.Default
    private Set<AuthRole> roles = new HashSet<>();

    /** How this account is named on records it acts on, or null for an employee. */
    public String supportSignature() {
        if (!isSupport()) {
            return null;
        }
        return (fullName != null && !fullName.isBlank() ? fullName : username) + " (Support)";
    }

    public boolean isSupport() {
        return userType == UserType.SUPPORT;
    }

    public boolean isFullSupport() {
        return isSupport() && supportLevel == SupportLevel.FULL;
    }

    /** The linked employee's number, or null for a support account. */
    public String getEmpNo() {
        return employee != null ? employee.getEmpNo() : null;
    }
}

