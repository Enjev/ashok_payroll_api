package com.jeevantech.payroll.repository.tams.projection;

import java.time.LocalDateTime;

public interface AutomaticReportRowProjection {
    Long getPunchId();
    String getEmpNo();
    String getEmpName();
    String getSalaryCategory();
    String getDivision();
    String getDepartment();
    String getDesignation();
    Integer getBranchId();
    String getBranchName();
    Integer getShiftId();
    String getShiftName();
    LocalDateTime getPunchTime();
    String getPunchDirection();
    String getDeviceId();
    String getDeviceName();
    String getPunchLocation();
    String getPunchSource();
}
