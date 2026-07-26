package com.jeevantech.payroll.dto.response.master;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GeoTreeResponse {
    private Integer geoId;
    private Integer parentGeoId;
    private String nodeName;
    private String nodeType;
    private String parentNodeName;
}

