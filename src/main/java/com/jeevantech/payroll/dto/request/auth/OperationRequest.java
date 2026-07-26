package com.jeevantech.payroll.dto.request.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OperationRequest {
    
    private Integer operationId; // Optional for updates

    @NotBlank(message = "Operation Name is required")
    @Size(max = 255, message = "Operation Name cannot exceed 255 characters")
    private String operationName;

    private Boolean isActive;
}

