package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpContactDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmpContactDetailRepository extends JpaRepository<EmpContactDetail, Integer> {

    Optional<EmpContactDetail> findFirstByEmployee_EmpNoOrderByIsPrimaryDesc(String empNo);

    List<EmpContactDetail> findByEmployee_EmpNoIn(List<String> empNos);

    Optional<EmpContactDetail> findByEmailId(String emailId);
    
    // Find primary contact by email (for forgot password and unique email lookups)
    Optional<EmpContactDetail> findFirstByEmailIdAndIsPrimaryTrue(String emailId);
    
    // Find first contact by email (fallback if no primary set)
    Optional<EmpContactDetail> findFirstByEmailId(String emailId);

    boolean existsByEmailId(String emailId);

    boolean existsByMobileNo(String mobileNo);

    // Custom queries to check for duplicates excluding a specific employee
    boolean existsByEmailIdAndEmployee_EmpNoNot(String emailId, String empNo);
    boolean existsByMobileNoAndEmployee_EmpNoNot(String mobileNo, String empNo);

    void deleteByEmployee_EmpNo(String empNo);
}

