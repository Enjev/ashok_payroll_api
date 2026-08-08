package com.jeevantech.payroll.dto.response.master;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class MasterPermissionSettingResponse {
    private Integer id;
    private Integer salaryCategoryId;
    private String salaryCategoryName;
    private Boolean isPermissionAllowed;
    private Integer totalHours;
    private Integer slots;
    private Boolean isActive;
}
