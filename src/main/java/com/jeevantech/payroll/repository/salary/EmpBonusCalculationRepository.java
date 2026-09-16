package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.EmpBonusCalculation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmpBonusCalculationRepository extends JpaRepository<EmpBonusCalculation, Long>, JpaSpecificationExecutor<EmpBonusCalculation> {

    boolean existsByCompany_CompanyIdAndCalculationYear(Integer companyId, Integer calculationYear);

    boolean existsByEmployee_EmpNoAndCompany_CompanyIdAndCalculationYear(String empNo, Integer companyId, Integer calculationYear);

    Optional<EmpBonusCalculation> findByEmployee_EmpNoAndCompany_CompanyIdAndCalculationYear(String empNo, Integer companyId, Integer calculationYear);

    List<EmpBonusCalculation> findByCompany_CompanyIdAndCalculationYear(Integer companyId, Integer calculationYear);

    List<EmpBonusCalculation> findByCalculationYear(Integer calculationYear);

    @Override
    @EntityGraph(attributePaths = {
            "employee",
            "employee.jobDetail",
            "employee.jobDetail.department",
            "employee.jobDetail.designation",
            "employee.jobDetail.branch",
            "employee.jobDetail.salaryCategory",
            "company"
    })
    Page<EmpBonusCalculation> findAll(Specification<EmpBonusCalculation> spec, Pageable pageable);

    @EntityGraph(attributePaths = {
            "employee",
            "employee.jobDetail",
            "employee.jobDetail.department",
            "employee.jobDetail.designation",
            "employee.jobDetail.branch",
            "employee.jobDetail.salaryCategory",
            "company"
    })
    List<EmpBonusCalculation> findByCalculationYearAndEmployee_EmpNoIn(Integer calculationYear, List<String> empNos);

    @Query("SELECT DISTINCT c.calculationYear FROM EmpBonusCalculation c ORDER BY c.calculationYear DESC")
    List<Integer> findDistinctCalculationYears();

    @Query("SELECT c FROM EmpBonusCalculation c " +
           "LEFT JOIN FETCH c.employee e " +
           "LEFT JOIN FETCH e.jobDetail jd " +
           "LEFT JOIN FETCH jd.branch b " +
           "LEFT JOIN FETCH jd.category cat " +
           "LEFT JOIN FETCH jd.salaryCategory sc " +
           "LEFT JOIN FETCH c.company comp " +
           "LEFT JOIN FETCH c.bonusMaster bm " +
           "WHERE c.id = :id")
    Optional<EmpBonusCalculation> findWithDetailsById(@Param("id") Long id);
}