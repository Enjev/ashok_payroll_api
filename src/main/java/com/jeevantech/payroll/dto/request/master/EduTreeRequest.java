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
public class EduTreeRequest {
    
    private Integer eduNodeId;
    private Integer parentNodeId;
    
    @NotBlank(message = "Node name is required")
    private String nodeName;
    
    @NotBlank(message = "Node type is required")
    @Pattern(regexp = "UNIVERSITY|INSTITUTION", message = "Node type must be UNIVERSITY or INSTITUTION")
    private String nodeType;
}

