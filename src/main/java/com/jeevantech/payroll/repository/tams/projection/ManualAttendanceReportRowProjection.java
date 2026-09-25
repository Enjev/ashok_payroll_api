package com.jeevantech.payroll.repository.tams.projection;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

public interface ManualAttendanceReportRowProjection {

    Long getPunchId();
    String getEmpNo();
    String getEmpName();
    String getSalaryCategory();
    String getDivision();
    String getDepartment();
    String getDesignation();
    Integer getBranchId();
    String getBranchName();
    LocalDate getAttendDate();
    String getStatus();
    Integer getShiftId();
    String getShiftName();
    LocalDateTime getPunchTime();
    String getPunchDirection();
    String getPunchLocation();
    String getPunchSource();
    LocalTime getInTime();
    LocalTime getOutTime();
}
