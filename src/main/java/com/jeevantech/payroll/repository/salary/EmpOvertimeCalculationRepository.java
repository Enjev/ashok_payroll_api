package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.EmpOvertimeCalculation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmpOvertimeCalculationRepository extends
        JpaRepository<EmpOvertimeCalculation, Long>,
        JpaSpecificationExecutor<EmpOvertimeCalculation> {

    boolean existsByCompany_CompanyIdAndCalculationYearAndCalculationMonth(
            Integer companyId, Integer calculationYear, Integer calculationMonth);

    List<EmpOvertimeCalculation> findByCompany_CompanyIdAndCalculationYearAndCalculationMonth(
            Integer companyId, Integer calculationYear, Integer calculationMonth);

    List<EmpOvertimeCalculation> findByCalculationYearAndCalculationMonthAndEmployee_EmpNoIn(
            Integer calculationYear, Integer calculationMonth, List<String> empNos);

    Optional<EmpOvertimeCalculation> findByCalculationYearAndCalculationMonthAndEmployee_EmpNo(
            Integer calculationYear, Integer calculationMonth, String empNo);

    @Query("SELECT c FROM EmpOvertimeCalculation c " +
           "JOIN FETCH c.employee e " +
           "LEFT JOIN FETCH e.jobDetail jd " +
           "LEFT JOIN FETCH jd.department " +
           "LEFT JOIN FETCH jd.designation " +
           "LEFT JOIN FETCH jd.branch " +
           "LEFT JOIN FETCH c.salaryCategory " +
           "WHERE c.company.companyId = :companyId " +
           "AND c.calculationYear = :year " +
           "AND c.calculationMonth = :month " +
           "AND c.employee.empNo IN :empNos")
    List<EmpOvertimeCalculation> findDetailedByCompanyAndYearAndMonthAndEmpNos(
            @Param("companyId") Integer companyId,
            @Param("year") Integer year,
            @Param("month") Integer month,
            @Param("empNos") List<String> empNos);
}