package com.jeevantech.payroll.dto.response.auth;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginResponse {
    private String accessToken;
    private String refreshToken;
    private String tokenType;
    private Long expiresIn; // Access token expiration in seconds
    private Long refreshExpiresIn; // Refresh token expiration in seconds
    private UserInfo user;
    
    private Boolean requires2Fa;
    private String tempAuthToken;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UserInfo {
        private Integer userId;
        private String username;
        private String empNo;
        private com.jeevantech.payroll.entity.auth.UserType userType;
        private com.jeevantech.payroll.entity.auth.SupportLevel supportLevel;
        private String fullName;
        private Boolean forcePwChange;
        private String employeePhotoId;
        private List<String> roles;
    }
}

