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
public class EntityRequest {
    
    private Integer entityId; // Optional for updates

    @NotBlank(message = "Entity Code is required")
    @Size(max = 100, message = "Entity Code cannot exceed 100 characters")
    private String entityCode;

    @NotBlank(message = "Entity Name is required")
    @Size(max = 255, message = "Entity Name cannot exceed 255 characters")
    private String entityName;

    private Boolean isActive;
}
