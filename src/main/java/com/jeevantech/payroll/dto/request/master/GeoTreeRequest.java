package com.jeevantech.payroll.dto.request.master;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GeoTreeRequest {
    
    private Integer geoId;
    private Integer parentGeoId;
    
    @NotBlank(message = "Node name is required")
    private String nodeName;
    
    @NotBlank(message = "Node type is required")
    @Pattern(regexp = "COUNTRY|STATE|DISTRICT", message = "Node type must be COUNTRY, STATE, or DISTRICT")
    private String nodeType;
}

