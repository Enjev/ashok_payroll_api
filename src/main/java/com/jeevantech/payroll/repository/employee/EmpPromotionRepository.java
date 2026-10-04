package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpPromotion;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmpPromotionRepository extends JpaRepository<EmpPromotion, Integer> {
    List<EmpPromotion> findByEmployeeEmpNoOrderByEffectiveDateDesc(String empNo);

    List<EmpPromotion> findByStatusOrderByEffectiveDateAsc(String status);

    List<EmpPromotion> findByStatusAndCurrentStageInOrderByEffectiveDateAscIdAsc(String status, java.util.Collection<String> stages);

    /** Ids of APPROVED promotions that are due (effective date reached) and not yet applied. */
    @Query("SELECT p.id FROM EmpPromotion p WHERE p.status = 'APPROVED' AND p.appliedAt IS NULL "
            + "AND p.effectiveDate <= :today ORDER BY p.effectiveDate, p.id")
    List<Integer> findDueApprovedIds(@Param("today") LocalDate today);

    /** Row lock so two instances (or an approval racing the job) can never act on the same promotion. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM EmpPromotion p WHERE p.id = :id")
    Optional<EmpPromotion> findByIdForUpdate(@Param("id") Integer id);
}
