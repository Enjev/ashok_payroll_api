package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpAttendDecideStaging;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmpAttendDecideStagingRepository extends JpaRepository<EmpAttendDecideStaging, Long> {

    // Every query here also fetches the employee's fitness and benefit details. They are inverse
    // one-to-ones, which Hibernate cannot make lazy without bytecode enhancement, so left out of
    // the query they were loaded one employee at a time: 858 extra round trips for 429
    // corrections, about 34 seconds against a remote database.


    /**
     * Lightweight rows (no entity graph) for the irregularity ranking: who, which flag, which day,
     * and whether the correction is still open. Same filters as the history list.
     */
    @Query("SELECT e.empNo, COALESCE(e.empName, d.empName), dep.lookupValue, d.flagType, d.attendDate, d.decision " +
           "FROM EmpAttendDecideStaging d " +
           "JOIN d.employee e " +
           "LEFT JOIN e.jobDetail j " +
           "LEFT JOIN j.department dep " +
           "LEFT JOIN d.branch b " +
           "WHERE d.attendDate BETWEEN :startDate AND :endDate " +
           "AND d.flagType IN :flags " +
           "AND (:branchId IS NULL OR b.branchId = :branchId) " +
           "AND (:divisionId IS NULL OR (j IS NOT NULL AND j.division IS NOT NULL AND j.division.lookupId = :divisionId)) " +
           "AND (:departmentId IS NULL OR (j IS NOT NULL AND j.department IS NOT NULL AND j.department.lookupId = :departmentId)) " +
           "AND (:designationId IS NULL OR (j IS NOT NULL AND j.designation IS NOT NULL AND j.designation.lookupId = :designationId)) " +
           "AND (:categoryId IS NULL OR (j IS NOT NULL AND ((j.salaryCategory IS NOT NULL AND j.salaryCategory.id = :categoryId) OR (j.category IS NOT NULL AND j.category.lookupId = :categoryId)))) " +
           "AND (:search IS NULL OR :search = '' OR LOWER(e.empNo) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(e.empName) LIKE LOWER(CONCAT('%', :search, '%')))")
    List<Object[]> findIrregularityRows(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("flags") java.util.Collection<String> flags,
            @Param("branchId") Integer branchId,
            @Param("divisionId") Integer divisionId,
            @Param("departmentId") Integer departmentId,
            @Param("designationId") Integer designationId,
            @Param("categoryId") Integer categoryId,
            @Param("search") String search);

    // ── Find by summary + flag (for upsert logic) ──
    Optional<EmpAttendDecideStaging> findByDailySummarySummaryIdAndFlagType(Long summaryId, String flagType);

    // ── Pending records by date range (with optional filters) ──
    @Query("SELECT d FROM EmpAttendDecideStaging d " +
           "LEFT JOIN FETCH d.employee e " +
           "LEFT JOIN FETCH e.jobDetail j " +
           "LEFT JOIN FETCH e.fitnessDetail " +
           "LEFT JOIN FETCH e.benefitDetail " +
           "LEFT JOIN FETCH d.branch b " +
           "LEFT JOIN FETCH d.dailySummary s " +
           "WHERE d.decision IN ('PENDING', 'EDITED') " +
           "AND d.attendDate BETWEEN :startDate AND :endDate " +
           "AND (:branchId IS NULL OR b.branchId = :branchId) " +
           "AND (:divisionId IS NULL OR (j IS NOT NULL AND j.division IS NOT NULL AND j.division.lookupId = :divisionId)) " +
           "AND (:departmentId IS NULL OR (j IS NOT NULL AND j.department IS NOT NULL AND j.department.lookupId = :departmentId)) " +
           "AND (:designationId IS NULL OR (j IS NOT NULL AND j.designation IS NOT NULL AND j.designation.lookupId = :designationId)) " +
           "AND (:categoryId IS NULL OR (j IS NOT NULL AND ((j.salaryCategory IS NOT NULL AND j.salaryCategory.id = :categoryId) OR (j.category IS NOT NULL AND j.category.lookupId = :categoryId)))) " +
           "AND (:search IS NULL OR :search = '' OR LOWER(e.empNo) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(e.empName) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(d.empName) LIKE LOWER(CONCAT('%', :search, '%'))) " +
           "ORDER BY d.attendDate ASC, e.empNo ASC")
    List<EmpAttendDecideStaging> findPendingByFilters(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("branchId") Integer branchId,
            @Param("divisionId") Integer divisionId,
            @Param("departmentId") Integer departmentId,
            @Param("designationId") Integer designationId,
            @Param("categoryId") Integer categoryId,
            @Param("search") String search);

    // ── Pending records by date range ──
    @Query("SELECT d FROM EmpAttendDecideStaging d " +
           "LEFT JOIN FETCH d.employee e " +
           "LEFT JOIN FETCH e.jobDetail j " +
           "LEFT JOIN FETCH e.fitnessDetail " +
           "LEFT JOIN FETCH e.benefitDetail " +
           "LEFT JOIN FETCH d.branch b " +
           "LEFT JOIN FETCH d.dailySummary s " +
           "WHERE d.decision IN ('PENDING', 'EDITED') " +
           "AND d.attendDate BETWEEN :startDate AND :endDate " +
           "ORDER BY d.attendDate ASC, e.empNo ASC")
    List<EmpAttendDecideStaging> findPendingByDateRange(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    // ── Pending records by date range + branch ──
    @Query("SELECT d FROM EmpAttendDecideStaging d " +
           "LEFT JOIN FETCH d.employee e " +
           "LEFT JOIN FETCH e.jobDetail j " +
           "LEFT JOIN FETCH e.fitnessDetail " +
           "LEFT JOIN FETCH e.benefitDetail " +
           "LEFT JOIN FETCH d.branch b " +
           "LEFT JOIN FETCH d.dailySummary s " +
           "WHERE d.decision IN ('PENDING', 'EDITED') " +
           "AND d.attendDate BETWEEN :startDate AND :endDate " +
           "AND b.branchId = :branchId " +
           "ORDER BY d.attendDate ASC, e.empNo ASC")
    List<EmpAttendDecideStaging> findPendingByDateRangeAndBranch(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("branchId") Integer branchId);

    // ── All records (any decision) with optional filters for history ──
    @Query("SELECT d FROM EmpAttendDecideStaging d " +
           "LEFT JOIN FETCH d.employee e " +
           "LEFT JOIN FETCH e.jobDetail j " +
           "LEFT JOIN FETCH e.fitnessDetail " +
           "LEFT JOIN FETCH e.benefitDetail " +
           "LEFT JOIN FETCH d.branch b " +
           "LEFT JOIN FETCH d.dailySummary s " +
           "WHERE d.attendDate BETWEEN :startDate AND :endDate " +
           "AND (:branchId IS NULL OR b.branchId = :branchId) " +
           "AND (:divisionId IS NULL OR (j IS NOT NULL AND j.division IS NOT NULL AND j.division.lookupId = :divisionId)) " +
           "AND (:departmentId IS NULL OR (j IS NOT NULL AND j.department IS NOT NULL AND j.department.lookupId = :departmentId)) " +
           "AND (:designationId IS NULL OR (j IS NOT NULL AND j.designation IS NOT NULL AND j.designation.lookupId = :designationId)) " +
           "AND (:categoryId IS NULL OR (j IS NOT NULL AND ((j.salaryCategory IS NOT NULL AND j.salaryCategory.id = :categoryId) OR (j.category IS NOT NULL AND j.category.lookupId = :categoryId)))) " +
           "AND (:search IS NULL OR :search = '' OR LOWER(e.empNo) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(e.empName) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(d.empName) LIKE LOWER(CONCAT('%', :search, '%'))) " +
           "ORDER BY d.attendDate DESC, e.empNo ASC")
    List<EmpAttendDecideStaging> findAllByFilters(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("branchId") Integer branchId,
            @Param("divisionId") Integer divisionId,
            @Param("departmentId") Integer departmentId,
            @Param("designationId") Integer designationId,
            @Param("categoryId") Integer categoryId,
            @Param("search") String search);

    /**
     * The distinct employee-days behind the history list, newest first — tiny rows, so the whole
     * key list is cheap to read and a page of it can be cut in memory. The history screen groups a
     * day's flags into one row, so it pages by day, not by flag.
     */
    @Query("SELECT DISTINCT d.attendDate, e.empNo FROM EmpAttendDecideStaging d " +
           "JOIN d.employee e " +
           "LEFT JOIN e.jobDetail j " +
           "LEFT JOIN d.branch b " +
           "WHERE d.attendDate BETWEEN :startDate AND :endDate " +
           "AND (:branchId IS NULL OR b.branchId = :branchId) " +
           "AND (:divisionId IS NULL OR (j IS NOT NULL AND j.division IS NOT NULL AND j.division.lookupId = :divisionId)) " +
           "AND (:departmentId IS NULL OR (j IS NOT NULL AND j.department IS NOT NULL AND j.department.lookupId = :departmentId)) " +
           "AND (:designationId IS NULL OR (j IS NOT NULL AND j.designation IS NOT NULL AND j.designation.lookupId = :designationId)) " +
           "AND (:categoryId IS NULL OR (j IS NOT NULL AND ((j.salaryCategory IS NOT NULL AND j.salaryCategory.id = :categoryId) OR (j.category IS NOT NULL AND j.category.lookupId = :categoryId)))) " +
           "AND (:search IS NULL OR :search = '' OR LOWER(e.empNo) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(e.empName) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(d.empName) LIKE LOWER(CONCAT('%', :search, '%'))) " +
           "ORDER BY d.attendDate DESC, e.empNo ASC")
    List<Object[]> findHistoryDayKeys(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("branchId") Integer branchId,
            @Param("divisionId") Integer divisionId,
            @Param("departmentId") Integer departmentId,
            @Param("designationId") Integer designationId,
            @Param("categoryId") Integer categoryId,
            @Param("search") String search);

    /** Every flag row on the given days for the given employees (a superset of the exact pairs). */
    @Query("SELECT d FROM EmpAttendDecideStaging d " +
           "LEFT JOIN FETCH d.employee e " +
           "LEFT JOIN FETCH e.jobDetail j " +
           "LEFT JOIN FETCH e.fitnessDetail " +
           "LEFT JOIN FETCH e.benefitDetail " +
           "LEFT JOIN FETCH d.branch b " +
           "LEFT JOIN FETCH d.dailySummary s " +
           "WHERE e.empNo IN :empNos AND d.attendDate IN :dates " +
           "ORDER BY d.attendDate DESC, e.empNo ASC")
    List<EmpAttendDecideStaging> findByEmpNosAndDates(
            @Param("empNos") java.util.Collection<String> empNos,
            @Param("dates") java.util.Collection<LocalDate> dates);

    // ── All records (any decision) by date range for history ──
    @Query("SELECT d FROM EmpAttendDecideStaging d " +
           "LEFT JOIN FETCH d.employee e " +
           "LEFT JOIN FETCH e.jobDetail j " +
           "LEFT JOIN FETCH e.fitnessDetail " +
           "LEFT JOIN FETCH e.benefitDetail " +
           "LEFT JOIN FETCH d.branch b " +
           "LEFT JOIN FETCH d.dailySummary s " +
           "WHERE d.attendDate BETWEEN :startDate AND :endDate " +
           "ORDER BY d.attendDate DESC, e.empNo ASC")
    List<EmpAttendDecideStaging> findAllByDateRange(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    // ── All records (any decision) by date range + branch for history ──
    @Query("SELECT d FROM EmpAttendDecideStaging d " +
           "LEFT JOIN FETCH d.employee e " +
           "LEFT JOIN FETCH e.jobDetail j " +
           "LEFT JOIN FETCH e.fitnessDetail " +
           "LEFT JOIN FETCH e.benefitDetail " +
           "LEFT JOIN FETCH d.branch b " +
           "LEFT JOIN FETCH d.dailySummary s " +
           "WHERE d.attendDate BETWEEN :startDate AND :endDate " +
           "AND b.branchId = :branchId " +
           "ORDER BY d.attendDate DESC, e.empNo ASC")
    List<EmpAttendDecideStaging> findAllByDateRangeAndBranch(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("branchId") Integer branchId);

    // ── By specific employee + date range ──
    @Query("SELECT d FROM EmpAttendDecideStaging d " +
           "LEFT JOIN FETCH d.employee e " +
           "LEFT JOIN FETCH e.jobDetail j " +
           "LEFT JOIN FETCH e.fitnessDetail " +
           "LEFT JOIN FETCH e.benefitDetail " +
           "LEFT JOIN FETCH d.branch b " +
           "LEFT JOIN FETCH d.dailySummary s " +
           "WHERE e.empNo = :empNo " +
           "AND d.attendDate BETWEEN :startDate AND :endDate " +
           "ORDER BY d.attendDate ASC")
    List<EmpAttendDecideStaging> findByEmployeeAndDateRange(
            @Param("empNo") String empNo,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    // ── Pending by employee list (for manager view) ──
    @Query("SELECT d FROM EmpAttendDecideStaging d " +
           "LEFT JOIN FETCH d.employee e " +
           "LEFT JOIN FETCH e.jobDetail j " +
           "LEFT JOIN FETCH e.fitnessDetail " +
           "LEFT JOIN FETCH e.benefitDetail " +
           "LEFT JOIN FETCH d.branch b " +
           "LEFT JOIN FETCH d.dailySummary s " +
           "WHERE d.decision IN ('PENDING', 'EDITED') " +
           "AND e.empNo IN :empNos " +
           "AND d.attendDate BETWEEN :startDate AND :endDate " +
           "ORDER BY d.attendDate ASC, e.empNo ASC")
    List<EmpAttendDecideStaging> findPendingByEmployeesAndDateRange(
            @Param("empNos") List<String> empNos,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    // ── Count pending records ──
    @Query("SELECT COUNT(d) FROM EmpAttendDecideStaging d WHERE d.decision IN ('PENDING', 'EDITED')")
    Long countPending();

    // ── Count pending by date range ──
    @Query("SELECT COUNT(d) FROM EmpAttendDecideStaging d " +
           "WHERE d.decision IN ('PENDING', 'EDITED') " +
           "AND d.attendDate BETWEEN :startDate AND :endDate")
    Long countPendingByDateRange(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    // ── Find by summary ID ──
    List<EmpAttendDecideStaging> findByDailySummarySummaryId(Long summaryId);

    // ── Find pending by flag type ──
    @Query("SELECT d FROM EmpAttendDecideStaging d " +
           "LEFT JOIN FETCH d.employee e " +
           "LEFT JOIN FETCH e.jobDetail j " +
           "LEFT JOIN FETCH e.fitnessDetail " +
           "LEFT JOIN FETCH e.benefitDetail " +
           "LEFT JOIN FETCH d.branch b " +
           "LEFT JOIN FETCH d.dailySummary s " +
           "WHERE d.decision IN ('PENDING', 'EDITED') " +
           "AND d.flagType = :flagType " +
           "AND d.attendDate BETWEEN :startDate AND :endDate " +
           "ORDER BY d.attendDate ASC")
    List<EmpAttendDecideStaging> findPendingByFlagTypeAndDateRange(
            @Param("flagType") String flagType,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    // ── Bulk find by IDs ──
    @Query("SELECT d FROM EmpAttendDecideStaging d " +
           "LEFT JOIN FETCH d.employee e " +
           "LEFT JOIN FETCH e.jobDetail j " +
           "LEFT JOIN FETCH e.fitnessDetail " +
           "LEFT JOIN FETCH e.benefitDetail " +
           "LEFT JOIN FETCH d.branch b " +
           "LEFT JOIN FETCH d.dailySummary s " +
           "WHERE d.decideId IN :decideIds")
    List<EmpAttendDecideStaging> findByDecideIdIn(@Param("decideIds") List<Long> decideIds);

    // ── Single find by ID with fetches ──
    @Query("SELECT d FROM EmpAttendDecideStaging d " +
           "LEFT JOIN FETCH d.employee e " +
           "LEFT JOIN FETCH e.jobDetail j " +
           "LEFT JOIN FETCH e.fitnessDetail " +
           "LEFT JOIN FETCH e.benefitDetail " +
           "LEFT JOIN FETCH d.branch b " +
           "LEFT JOIN FETCH d.dailySummary s " +
           "WHERE d.decideId = :decideId")
    Optional<EmpAttendDecideStaging> findByIdWithFetches(@Param("decideId") Long decideId);
}
