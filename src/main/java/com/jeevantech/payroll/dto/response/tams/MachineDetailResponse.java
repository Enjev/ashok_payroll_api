package com.jeevantech.payroll.dto.response.tams;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MachineDetailResponse {
    private DeviceResponse device;
    private long punchesToday;
    private long punchesWaiting;
    private long punchesNeedingReview;
}
