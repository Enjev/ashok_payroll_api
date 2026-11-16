package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpFitnessDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface EmpFitnessDetailRepository extends JpaRepository<EmpFitnessDetail, Integer> {

    /**
     * The employee's fitness row with its two lookups, which every reader of it shows. Both are
     * to-one, so joining them adds no rows. Replaces the old fetch through {@code EmpMaster}.
     */
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"bloodGroup", "handicapCategory"})
    Optional<EmpFitnessDetail> findByEmployee_EmpNo(String empNo);

    void deleteByEmployee_EmpNo(String empNo);
}

