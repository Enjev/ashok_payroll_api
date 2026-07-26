package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpShiftRoster;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmpShiftRosterRepository extends JpaRepository<EmpShiftRoster, Integer> {

       List<EmpShiftRoster> findByEmployeeEmpNo(String empNo);

       List<EmpShiftRoster> findByBranchBranchId(Integer branchId);

       @Query("SELECT r FROM EmpShiftRoster r WHERE r.employee.empNo = :empNo AND " +
                     "(r.effectiveTo IS NULL OR r.effectiveTo >= :date) AND r.effectiveFrom <= :date")
       Optional<EmpShiftRoster> findCurrentRosterByEmployee(@Param("empNo") String empNo,
                     @Param("date") LocalDate date);

       @Query("SELECT r FROM EmpShiftRoster r WHERE r.branch.branchId = :branchId AND " +
                     "(r.effectiveTo IS NULL OR r.effectiveTo >= :date) AND r.effectiveFrom <= :date")
       List<EmpShiftRoster> findCurrentRostersByBranch(@Param("branchId") Integer branchId,
                     @Param("date") LocalDate date);

       @Query("SELECT r FROM EmpShiftRoster r WHERE r.employee.empNo = :empNo AND r.effectiveTo IS NULL")
       Optional<EmpShiftRoster> findActiveRosterByEmployee(@Param("empNo") String empNo);

       @Query("SELECT r FROM EmpShiftRoster r LEFT JOIN r.employee e LEFT JOIN r.shift s LEFT JOIN r.branch b " +
              "WHERE (:searchTerm IS NULL OR :searchTerm = '' OR " +
              "LOWER(e.empName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
              "LOWER(e.empNo) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
              "LOWER(s.shiftName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
              "LOWER(b.branchName) LIKE LOWER(CONCAT('%', :searchTerm, '%'))) " +
              "AND (:branchId IS NULL OR b.branchId = :branchId) " +
              "AND (:deptId IS NULL OR e.jobDetail.department.lookupId = :deptId) " +
              "AND (:designationId IS NULL OR e.jobDetail.designation.lookupId = :designationId)")
       org.springframework.data.domain.Page<EmpShiftRoster> searchRosters(
              @Param("searchTerm") String searchTerm,
              @Param("branchId") Integer branchId,
              @Param("deptId") Integer deptId,
              @Param("designationId") Integer designationId,
              org.springframework.data.domain.Pageable pageable);

       @Query("SELECT COUNT(r) > 0 FROM EmpShiftRoster r WHERE r.employee.empNo = :empNo AND " +
              "r.effectiveFrom <= :newTo AND (r.effectiveTo IS NULL OR r.effectiveTo >= :newFrom) " +
              "AND (:excludeRosterId IS NULL OR r.rosterId <> :excludeRosterId)")
       boolean existsOverlappingRoster(
              @Param("empNo") String empNo,
              @Param("newFrom") java.time.LocalDate newFrom,
              @Param("newTo") java.time.LocalDate newTo,
              @Param("excludeRosterId") Integer excludeRosterId);
}
