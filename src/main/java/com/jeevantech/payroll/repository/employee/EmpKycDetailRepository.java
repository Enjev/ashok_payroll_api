package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpKycDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmpKycDetailRepository extends JpaRepository<EmpKycDetail, Integer> {

    List<EmpKycDetail> findByEmployee_EmpNo(String empNo);

    Optional<EmpKycDetail> findByEmployee_EmpNoAndKycType_LookupId(String empNo, Integer kycTypeId);

    void deleteByEmployee_EmpNo(String empNo);
}

