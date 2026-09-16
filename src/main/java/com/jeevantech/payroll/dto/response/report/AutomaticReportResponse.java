package com.jeevantech.payroll.dto.response.report;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AutomaticReportResponse {

    private Long punchId;
    private String empNo;
    private String empName;
    private String salaryCategory;
    private String division;
    private String department;
    private String designation;
    private Integer branchId;
    private String branchName;
    private Integer shiftId;
    private String shiftName;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime punchTime;

    private String punchDirection; // IN, OUT
    private String deviceId;
    private String deviceName;
    private String punchLocation;
    private String punchSource;
}
