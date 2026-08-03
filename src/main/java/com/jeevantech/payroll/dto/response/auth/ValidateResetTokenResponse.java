package com.jeevantech.payroll.dto.response.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Response for password reset token validation")
public class ValidateResetTokenResponse {
    
    @Schema(description = "Whether the token is valid (not used and not expired)", example = "true")
    private Boolean isValid;
    
    @Schema(description = "Whether the token is expired", example = "false")
    private Boolean isExpired;
    
    @Schema(description = "Whether the token has been used", example = "false")
    private Boolean isUsed;
    
    @Schema(description = "Remaining time in seconds until expiration", example = "450")
    private Long remainingSeconds;
    
    @Schema(description = "Human-readable message about token status", example = "Token is valid")
    private String message;
}
