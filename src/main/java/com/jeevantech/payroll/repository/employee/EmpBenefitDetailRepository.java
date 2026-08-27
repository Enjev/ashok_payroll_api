package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpBenefitDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmpBenefitDetailRepository extends JpaRepository<EmpBenefitDetail, Integer> {

    Optional<EmpBenefitDetail> findByEmployee_EmpNo(String empNo);

    /**
     * Bulk load benefit details for a payroll run — one query instead of one per employee.
     *
     * <p>These rows carry {@code is_pf} and {@code is_esi}, which are the ONLY gates on the
     * statutory deductions. Note both default to {@code false} on the entity, so an employee with
     * <b>no row at all</b> must be treated as a configuration error by the caller, never silently as
     * "not eligible" — otherwise PF quietly stops for people who should have it.</p>
     */
    /** Employee numbers that HAVE a benefit-detail row — a projection, for the eligibility check. */
    @Query("SELECT b.employee.empNo FROM EmpBenefitDetail b WHERE b.employee.empNo IN :empNos")
    List<String> findEmpNosWithBenefitDetail(@Param("empNos") List<String> empNos);

    @Query("SELECT b FROM EmpBenefitDetail b JOIN FETCH b.employee e WHERE e.empNo IN :empNos")
    List<EmpBenefitDetail> findByEmployee_EmpNoIn(@Param("empNos") List<String> empNos);

    void deleteByEmployee_EmpNo(String empNo);
}

