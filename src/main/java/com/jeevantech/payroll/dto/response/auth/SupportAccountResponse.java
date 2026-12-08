package com.jeevantech.payroll.dto.response.auth;

import com.jeevantech.payroll.entity.auth.SupportLevel;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class SupportAccountResponse {
    private Integer userId;
    private String username;
    private String fullName;
    private String email;
    private SupportLevel supportLevel;
    private Boolean isActive;
    private LocalDateTime lastLoginAt;
    private Boolean forcePwChange;
    private LocalDateTime otpLockoutUntil;
}
