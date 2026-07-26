package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpLeaveBalance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmpLeaveBalanceRepository extends JpaRepository<EmpLeaveBalance, Long> {

    List<EmpLeaveBalance> findByEmployeeEmpNo(String empNo);

    List<EmpLeaveBalance> findByEmployeeEmpNoAndFinancialYear(String empNo, String financialYear);

    Optional<EmpLeaveBalance> findByEmployeeEmpNoAndLeaveTypeLeaveTypeIdAndFinancialYear(
            String empNo, Integer leaveTypeId, String financialYear);

    @Query("SELECT b FROM EmpLeaveBalance b WHERE b.employee.empNo = :empNo AND " +
           "b.financialYear = :financialYear AND b.leaveType.isActive = true")
    List<EmpLeaveBalance> findActiveBalancesByEmployeeAndYear(
            @Param("empNo") String empNo,
            @Param("financialYear") String financialYear);

    @Query("SELECT b FROM EmpLeaveBalance b JOIN FETCH b.leaveType WHERE b.employee.empNo = :empNo AND " +
           "b.financialYear = :financialYear")
    List<EmpLeaveBalance> findByEmployeeAndYearWithLeaveType(
            @Param("empNo") String empNo,
            @Param("financialYear") String financialYear);

    boolean existsByEmployeeEmpNoAndLeaveTypeLeaveTypeIdAndFinancialYear(
            String empNo, Integer leaveTypeId, String financialYear);
}

