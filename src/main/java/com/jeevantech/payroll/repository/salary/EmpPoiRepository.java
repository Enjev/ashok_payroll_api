package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.EmpPoi;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EmpPoiRepository extends JpaRepository<EmpPoi, Long> {

    List<EmpPoi> findByEmployee_EmpNoAndFinancialYearOrderByCreatedDateTimeDesc(String empNo, String financialYear);
    
    List<EmpPoi> findByFinancialYearOrderByCreatedDateTimeDesc(String financialYear);
}
