package com.jeevantech.payroll.dto.request.auth;

import com.jeevantech.payroll.entity.auth.SupportLevel;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** Only the fields that are present are changed. */
@Data
public class UpdateSupportAccountRequest {
    @Size(max = 150)
    private String fullName;

    @Email
    @Size(max = 150)
    private String email;

    private SupportLevel supportLevel;

    private Boolean isActive;
}
