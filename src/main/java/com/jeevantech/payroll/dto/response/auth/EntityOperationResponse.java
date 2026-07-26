package com.jeevantech.payroll.dto.response.auth;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EntityOperationResponse {

    private Integer entityOperationId;
    private Integer entityId;
    private String entityName;
    private Integer operationId;
    private String operationName;
    private Boolean isActive;
}

