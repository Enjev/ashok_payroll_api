package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpBankDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface EmpBankDetailRepository extends JpaRepository<EmpBankDetail, Integer> {

    Optional<EmpBankDetail> findByEmployee_EmpNo(String empNo);

    boolean existsByAcNo(String acNo);

    void deleteByEmployee_EmpNo(String empNo);
}

