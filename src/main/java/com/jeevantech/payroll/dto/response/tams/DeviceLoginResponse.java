package com.jeevantech.payroll.dto.response.tams;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DeviceLoginResponse {

    private String accessToken;
    private Long deviceId;
    private String deviceName;
    private String deviceUsername;
    private String locationId;
    private Integer branchId;
    private String branchName;
    private boolean firstLogin;
}
