package com.jeevantech.payroll.dto.response.master;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EduTreeResponse {
    private Integer eduNodeId;
    private Integer parentNodeId;
    private String nodeName;
    private String nodeType;
    private String parentNodeName;
}

