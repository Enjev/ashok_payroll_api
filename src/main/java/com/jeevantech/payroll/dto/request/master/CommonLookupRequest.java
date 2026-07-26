package com.jeevantech.payroll.dto.request.master;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CommonLookupRequest {
    
    private Integer lookupId;
    
    @NotBlank(message = "Category code is required")
    @Size(max = 50, message = "Category code must not exceed 50 characters")
    private String categoryCode;
    
    @NotBlank(message = "Lookup value is required")
    @Size(max = 255, message = "Lookup value must not exceed 255 characters")
    private String lookupValue;
    
    private Boolean isActive;
}

