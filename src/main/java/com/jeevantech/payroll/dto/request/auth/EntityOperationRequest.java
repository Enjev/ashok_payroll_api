package com.jeevantech.payroll.dto.request.auth;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EntityOperationRequest {

    private Integer entityOperationId; // optional for update

    @NotNull(message = "Entity ID is required")
    private Integer entityId;

    @NotNull(message = "Operation ID is required")
    private Integer operationId;

    private Boolean isActive;
}

