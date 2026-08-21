package com.jeevantech.payroll.dto.request.auth;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class VerifyOtpRequest {
    @NotBlank(message = "Temporary auth token is required")
    private String tempAuthToken;

    @NotBlank(message = "OTP code is required")
    private String otpCode;
}
