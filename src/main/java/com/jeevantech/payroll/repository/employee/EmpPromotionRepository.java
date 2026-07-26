package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpPromotion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface EmpPromotionRepository extends JpaRepository<EmpPromotion, Integer> {
    List<EmpPromotion> findByEmployeeEmpNoOrderByEffectiveDateDesc(String empNo);
}
