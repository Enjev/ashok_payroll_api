package com.jeevantech.payroll.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A machine the biometric report can be filtered by. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReportDeviceOption {
    private Long deviceId;
    private String deviceName;
    private Integer deviceNo;
    private String esslSerial;
    private String status;
}
