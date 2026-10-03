package com.jeevantech.payroll.dto.request.tams;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class DevicePasswordResetRequest {
    @NotBlank(message = "Password cannot be blank")
    private String password;
}