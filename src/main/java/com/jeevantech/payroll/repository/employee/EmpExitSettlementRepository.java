package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpExitSettlement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface EmpExitSettlementRepository extends JpaRepository<EmpExitSettlement, Long> {

    Optional<EmpExitSettlement> findByEmployee_EmpNoAndExitDetail_Id(String empNo, Integer exitId);
    
    Optional<EmpExitSettlement> findByExitDetail_Id(Integer exitId);
    
    boolean existsByExitDetail_Id(Integer exitId);
}
