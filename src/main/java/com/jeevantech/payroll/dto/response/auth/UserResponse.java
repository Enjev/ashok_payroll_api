package com.jeevantech.payroll.dto.response.auth;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserResponse {
    private Integer userId;
    private String empNo;
    private com.jeevantech.payroll.entity.auth.UserType userType;
    private com.jeevantech.payroll.entity.auth.SupportLevel supportLevel;
    private String fullName;
    private String username;
    private Boolean isActive;
    private Boolean canLogin;
    private LocalDateTime lastLoginAt;
    private Boolean forcePwChange;
    private Boolean is2faEnabled;
    private LocalDateTime otpLockoutUntil;
    private Integer failedOtpAttempts;
    private String employeePhotoId;
    private List<String> roles;
}

