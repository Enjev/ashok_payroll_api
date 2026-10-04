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

       /**
        * The roster rows live on {@code date}, newest assignment first.
        *
        * <p>Ordered and returned as a list on purpose. Overlapping rows should not exist, but when
        * they did this query returned {@code Optional} and Spring Data threw on the second row —
        * which aborted punch recording entirely for that employee. Taking the most recent assignment
        * instead degrades a data problem into a defensible answer.
        */
       @Query("SELECT r FROM EmpShiftRoster r WHERE r.employee.empNo = :empNo AND " +
                     "(r.effectiveTo IS NULL OR r.effectiveTo >= :date) AND r.effectiveFrom <= :date " +
                     "ORDER BY r.effectiveFrom DESC, r.rosterId DESC")
       List<EmpShiftRoster> findRostersLiveOn(@Param("empNo") String empNo,
                     @Param("date") LocalDate date);

       default Optional<EmpShiftRoster> findCurrentRosterByEmployee(String empNo, LocalDate date) {
              List<EmpShiftRoster> live = findRostersLiveOn(empNo, date);
              return live.isEmpty() ? Optional.empty() : Optional.of(live.get(0));
       }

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
              "AND (:divisionId IS NULL OR e.jobDetail.division.lookupId = :divisionId) " +
              "AND (:shiftId IS NULL OR s.shiftId = :shiftId) " +
              "AND (:deptId IS NULL OR e.jobDetail.department.lookupId = :deptId) " +
              "AND (:designationId IS NULL OR e.jobDetail.designation.lookupId = :designationId) " +
              "AND (:salaryCategoryId IS NULL OR e.jobDetail.salaryCategory.id = :salaryCategoryId) " +
              "AND (:gender IS NULL OR :gender = '' OR LOWER(e.gender) = LOWER(:gender)) " +
              "AND (:accommodationId IS NULL OR e.jobDetail.accommodation.lookupId = :accommodationId)")
       org.springframework.data.domain.Page<EmpShiftRoster> searchRosters(
              @Param("searchTerm") String searchTerm,
              @Param("branchId") Integer branchId,
              @Param("divisionId") Integer divisionId,
              @Param("shiftId") Integer shiftId,
              @Param("deptId") Integer deptId,
              @Param("designationId") Integer designationId,
              @Param("salaryCategoryId") Integer salaryCategoryId,
              @Param("gender") String gender,
              @Param("accommodationId") Integer accommodationId,
              org.springframework.data.domain.Pageable pageable);

       /**
        * Every roster row live on {@code date} whose shift is part of the rotation loop.
        * This is the rotation job's one read: it drives the whole run, so employee, shift and
        * branch are fetched eagerly rather than lazily per row.
        */
       @Query("SELECT r FROM EmpShiftRoster r " +
              "JOIN FETCH r.employee e JOIN FETCH r.shift s JOIN FETCH r.branch " +
              "WHERE s.isRotational = true AND s.isActive = true " +
              "AND r.effectiveFrom <= :date AND (r.effectiveTo IS NULL OR r.effectiveTo >= :date) " +
              "ORDER BY e.empNo")
       List<EmpShiftRoster> findRotationalRostersLiveOn(@Param("date") LocalDate date);

       /**
        * True once the rotation job has already written this employee's row for {@code date}.
        * This is what makes a re-run a no-op instead of advancing everybody a second step.
        */
       @Query("SELECT COUNT(r) > 0 FROM EmpShiftRoster r WHERE r.employee.empNo = :empNo " +
              "AND r.effectiveFrom = :date AND r.source = 'ROTATION'")
       boolean existsRotationRowFor(@Param("empNo") String empNo, @Param("date") LocalDate date);

       /** Headcount per shift for the rotation status screen. */
       @Query("SELECT COUNT(r) FROM EmpShiftRoster r WHERE r.shift.shiftId = :shiftId " +
              "AND r.effectiveFrom <= :date AND (r.effectiveTo IS NULL OR r.effectiveTo >= :date)")
       long countEmployeesOnShiftOn(@Param("shiftId") Integer shiftId, @Param("date") LocalDate date);

       @Query("SELECT COUNT(r) > 0 FROM EmpShiftRoster r WHERE r.employee.empNo = :empNo AND " +
              "r.effectiveFrom <= :newTo AND (r.effectiveTo IS NULL OR r.effectiveTo >= :newFrom) " +
              "AND (:excludeRosterId IS NULL OR r.rosterId <> :excludeRosterId)")
       boolean existsOverlappingRoster(
              @Param("empNo") String empNo,
              @Param("newFrom") java.time.LocalDate newFrom,
              @Param("newTo") java.time.LocalDate newTo,
              @Param("excludeRosterId") Integer excludeRosterId);
}
