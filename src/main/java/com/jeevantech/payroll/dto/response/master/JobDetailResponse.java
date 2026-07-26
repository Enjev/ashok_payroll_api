package com.jeevantech.payroll.dto.response.master;

import lombok.Data;

@Data
public class JobDetailResponse {
    private Integer jobDetailId;
    private String jobDetailName;
    private String description;
    private Integer isActive;
}
