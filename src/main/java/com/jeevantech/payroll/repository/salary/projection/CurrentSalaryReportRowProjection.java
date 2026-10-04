package com.jeevantech.payroll.repository.salary.projection;

import java.math.BigDecimal;
import java.time.LocalDate;

public interface CurrentSalaryReportRowProjection {
    String getEmpNo();
    String getEmpName();
    String getDepartment();
    String getDivision();
    String getDesignation();
    String getSalaryCategory();
    Integer getBranchId();
    String getBranchName();
    String getGrade();
    LocalDate getDos();
    LocalDate getDoj();
    Long getSaId();
    BigDecimal getSaBasic();
    BigDecimal getEgaTotal();
    BigDecimal getEgaIncrement();
}
