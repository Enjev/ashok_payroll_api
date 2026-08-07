package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

public interface EmpSalaryAssignmentRepository
        extends JpaRepository<EmpSalaryAssignment, Long>, JpaSpecificationExecutor<EmpSalaryAssignment> {

    Optional<EmpSalaryAssignment> findFirstByEmployee_EmpNoAndEffectiveToIsNull(String empNo);

    Optional<EmpSalaryAssignment> findFirstByEmployee_EmpNoAndStatusAndEffectiveToIsNull(String empNo, String status);

    List<EmpSalaryAssignment> findByEmployee_EmpNoInAndStatusAndEffectiveToIsNull(List<String> empNos, String status);

    List<EmpSalaryAssignment> findByEmployee_EmpNoOrderByEffectiveDateDesc(String empNo);

    Page<EmpSalaryAssignment> findByEmployee_EmpNo(String empNo, Pageable pageable);

    boolean existsByEmployee_EmpNoAndEffectiveToIsNull(String empNo);
    
    boolean existsByEmployee_EmpNoAndStatusInAndEffectiveToIsNull(String empNo, List<String> statuses);
}
