package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.EmpIncentiveDedn;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface EmpIncentiveDednRepository
        extends JpaRepository<EmpIncentiveDedn, Long>, JpaSpecificationExecutor<EmpIncentiveDedn> {

    Page<EmpIncentiveDedn> findByEmployee_EmpNo(String empNo, Pageable pageable);
}
