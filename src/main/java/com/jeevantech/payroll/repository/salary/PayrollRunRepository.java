package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.PayrollRun;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PayrollRunRepository extends JpaRepository<PayrollRun, Long> {

    Optional<PayrollRun> findByPayMonthAndRunType(String payMonth, String runType);

    List<PayrollRun> findByPayMonth(String payMonth);
}
