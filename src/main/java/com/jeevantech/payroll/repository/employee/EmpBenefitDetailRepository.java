package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpBenefitDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface EmpBenefitDetailRepository extends JpaRepository<EmpBenefitDetail, Integer> {

    Optional<EmpBenefitDetail> findByEmployee_EmpNo(String empNo);

    void deleteByEmployee_EmpNo(String empNo);
}

