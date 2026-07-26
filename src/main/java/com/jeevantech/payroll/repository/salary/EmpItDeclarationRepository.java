package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.EmpItDeclaration;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EmpItDeclarationRepository extends JpaRepository<EmpItDeclaration, Long> {

    Optional<EmpItDeclaration> findByEmployee_EmpNoAndFinancialYear(String empNo, String financialYear);
    
    List<EmpItDeclaration> findByFinancialYear(String financialYear);
}
