package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpExitDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmpExitDetailRepository extends JpaRepository<EmpExitDetail, Integer> {
    Optional<EmpExitDetail> findByEmployeeEmpNo(String empNo);
    
    @Query("SELECT e FROM EmpExitDetail e " +
           "JOIN FETCH e.employee emp " +
           "LEFT JOIN FETCH emp.jobDetail jd " +
           "LEFT JOIN FETCH jd.branch " +
           "LEFT JOIN FETCH jd.department " +
           "LEFT JOIN FETCH jd.designation " +
           "LEFT JOIN FETCH jd.division " +
           "LEFT JOIN FETCH jd.salaryCategory " +
           "LEFT JOIN FETCH jd.accommodation " +
           "WHERE e.status = :status")
    List<EmpExitDetail> findByStatus(@Param("status") String status);
    
    @Query("SELECT e FROM EmpExitDetail e WHERE e.employee.empNo = :empNo AND e.status = :status")
    List<EmpExitDetail> findByEmployeeEmpNoAndStatus(@Param("empNo") String empNo, @Param("status") String status);
    
    List<EmpExitDetail> findByEmployeeEmpNoInAndStatus(List<String> empNos, String status);
    
    List<EmpExitDetail> findByEmployeeEmpNoOrderByIdDesc(String empNo);

    @Query("SELECT e FROM EmpExitDetail e WHERE e.status = :status ORDER BY e.id DESC")
    List<EmpExitDetail> findAllByStatus(@Param("status") String status);
    
    @Query("SELECT e FROM EmpExitDetail e WHERE e.status = :status AND e.employee.empNo IN (SELECT j.employee.empNo FROM EmpJobDetail j JOIN j.reportingManagers rm WHERE rm.manager.empNo = :approverEmpNo)")
    List<EmpExitDetail> findPendingResignationsByApprover(@Param("approverEmpNo") String approverEmpNo, @Param("status") String status);

    @Query("SELECT e FROM EmpExitDetail e " +
           "JOIN FETCH e.employee emp " +
           "LEFT JOIN FETCH emp.jobDetail jd " +
           "LEFT JOIN FETCH jd.division " +
           "LEFT JOIN FETCH jd.department " +
           "LEFT JOIN FETCH jd.branch " +
           "WHERE e.lastWorkingDay BETWEEN :startDate AND :endDate")
    List<EmpExitDetail> findExitsBetweenDates(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @Query("SELECT e FROM EmpExitDetail e WHERE e.status = 'APPROVED' AND e.lastWorkingDay < :today")
    List<EmpExitDetail> findApprovedResignationsWithPastLastWorkingDay(@Param("today") LocalDate today);

}
