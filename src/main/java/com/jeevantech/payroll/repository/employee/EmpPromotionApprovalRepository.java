package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpPromotionApproval;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface EmpPromotionApprovalRepository extends JpaRepository<EmpPromotionApproval, Integer> {
    List<EmpPromotionApproval> findByPromotionIdOrderByIdAsc(Integer promotionId);

    List<EmpPromotionApproval> findByPromotionIdInOrderByIdAsc(Collection<Integer> promotionIds);
}
