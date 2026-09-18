package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpEarnedLeaveCalculation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmpEarnedLeaveCalculationRepository extends JpaRepository<EmpEarnedLeaveCalculation, Long>,
        JpaSpecificationExecutor<EmpEarnedLeaveCalculation> {

    Optional<EmpEarnedLeaveCalculation> findByEmployee_EmpNoAndCalculationYear(String empNo, Integer calculationYear);

    List<EmpEarnedLeaveCalculation> findByCalculationYear(Integer calculationYear);

    List<EmpEarnedLeaveCalculation> findByCalculationYearAndEmployee_EmpNoIn(Integer calculationYear, List<String> empNos);

    boolean existsByCalculationYear(Integer calculationYear);

    @Query("SELECT DISTINCT c.calculationYear FROM EmpEarnedLeaveCalculation c ORDER BY c.calculationYear DESC")
    List<Integer> findDistinctCalculationYears();

    @Query("SELECT c FROM EmpEarnedLeaveCalculation c JOIN FETCH c.employee e WHERE c.calculationYear = :year")
    List<EmpEarnedLeaveCalculation> findAllByYearWithEmployee(@Param("year") Integer year);

    @Override
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {
            "employee",
            "employee.jobDetail",
            "employee.jobDetail.department",
            "employee.jobDetail.designation",
            "employee.jobDetail.branch",
            "employee.jobDetail.category"
    })
    org.springframework.data.domain.Page<EmpEarnedLeaveCalculation> findAll(
            org.springframework.data.jpa.domain.Specification<EmpEarnedLeaveCalculation> spec,
            org.springframework.data.domain.Pageable pageable);
}