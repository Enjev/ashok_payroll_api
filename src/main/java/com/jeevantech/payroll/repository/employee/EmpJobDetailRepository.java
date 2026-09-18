package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmpJobDetailRepository extends JpaRepository<EmpJobDetail, Integer> {

    Optional<EmpJobDetail> findByEmployee_EmpNo(String empNo);

    @Query("SELECT j FROM EmpJobDetail j JOIN j.reportingManagers rm WHERE rm.manager.empNo = :managerEmpNo")
    List<EmpJobDetail> findByReportsTo(@Param("managerEmpNo") String managerEmpNo);

    @Query("SELECT j FROM EmpJobDetail j WHERE j.department.lookupId = :departmentId")
    List<EmpJobDetail> findByDepartment(@Param("departmentId") Integer departmentId);

    void deleteByEmployee_EmpNo(String empNo);

    @Query("SELECT j FROM EmpJobDetail j " +
           "JOIN FETCH j.employee emp " +
           "LEFT JOIN FETCH j.division " +
           "LEFT JOIN FETCH j.department " +
           "LEFT JOIN FETCH j.branch " +
           "WHERE j.dateOfJoining BETWEEN :startDate AND :endDate")
    List<EmpJobDetail> findJoiningsBetweenDates(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

}
