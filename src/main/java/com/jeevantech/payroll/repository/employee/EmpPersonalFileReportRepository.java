package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpPersonalFileReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface EmpPersonalFileReportRepository extends JpaRepository<EmpPersonalFileReport, Long> {

    Optional<EmpPersonalFileReport> findByEmployee_EmpNoAndLang(String empNo, String lang);
}
