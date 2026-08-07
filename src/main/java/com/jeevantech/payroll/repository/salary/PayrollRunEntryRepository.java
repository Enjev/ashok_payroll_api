package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.PayrollRunEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PayrollRunEntryRepository extends JpaRepository<PayrollRunEntry, Long> {

    List<PayrollRunEntry> findByPayrollRun_Id(Long runId);

    Optional<PayrollRunEntry> findByPayrollRun_IdAndEmployee_EmpNo(Long runId, String empNo);

}
