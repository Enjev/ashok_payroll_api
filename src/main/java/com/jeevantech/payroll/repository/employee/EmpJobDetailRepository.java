package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmpJobDetailRepository extends JpaRepository<EmpJobDetail, Integer> {

    Optional<EmpJobDetail> findByEmployee_EmpNo(String empNo);

    /**
     * Active employees with their org units, for the Week Off report. Filtering by branch / division /
     * department is optional; the search matches employee number or name.
     */
    @Query("SELECT j FROM EmpJobDetail j " +
           "JOIN FETCH j.employee e " +
           "LEFT JOIN FETCH j.branch b " +
           "LEFT JOIN FETCH j.division dv " +
           "LEFT JOIN FETCH j.department dp " +
           "LEFT JOIN FETCH j.designation dg " +
           "LEFT JOIN FETCH j.salaryCategory sc " +
           "WHERE (e.status = 'ACTIVE' OR e.status IS NULL) " +
           "AND (:branchId IS NULL OR b.branchId = :branchId) " +
           "AND (:divisionId IS NULL OR dv.lookupId = :divisionId) " +
           "AND (:departmentId IS NULL OR dp.lookupId = :departmentId) " +
           "AND (:salaryCategoryId IS NULL OR sc.id = :salaryCategoryId) " +
           "AND (:searchPattern IS NULL OR LOWER(e.empNo) LIKE :searchPattern OR LOWER(e.empName) LIKE :searchPattern) " +
           "ORDER BY e.empNo")
    List<EmpJobDetail> findActiveForWeekOffReport(@Param("branchId") Integer branchId,
                                                  @Param("divisionId") Integer divisionId,
                                                  @Param("departmentId") Integer departmentId,
                                                  @Param("salaryCategoryId") Integer salaryCategoryId,
                                                  @Param("searchPattern") String searchPattern);

    /**
     * Bulk org-unit lookup for visibility scoping of punch / assignment lists
     * (Work Management). Org relations are fetch-joined so the scope check can
     * read branch / division / department ids outside a transaction.
     */
    @Query("SELECT j FROM EmpJobDetail j " +
           "JOIN FETCH j.employee " +
           "LEFT JOIN FETCH j.division " +
           "LEFT JOIN FETCH j.department " +
           "LEFT JOIN FETCH j.branch " +
           "WHERE j.employee.empNo IN :empNos")
    List<EmpJobDetail> findWithOrgUnitsByEmpNos(@Param("empNos") Collection<String> empNos);

    /** Department and designation names for a batch of employees, fetched in one query. */
    @Query("SELECT j FROM EmpJobDetail j " +
           "JOIN FETCH j.employee " +
           "LEFT JOIN FETCH j.department " +
           "LEFT JOIN FETCH j.designation " +
           "WHERE j.employee.empNo IN :empNos")
    List<EmpJobDetail> findWithDepartmentAndDesignationByEmpNos(@Param("empNos") Collection<String> empNos);

    @Query("SELECT j FROM EmpJobDetail j JOIN j.reportingManagers rm WHERE rm.manager.empNo = :managerEmpNo AND (j.employee.status = 'ACTIVE' OR j.employee.status IS NULL)")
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

    /**
     * Absenteeism / Exception Report — Step 1 of the two-step optimized fetch.
     *
     * <p>Returns only the {@code empNo} strings whose job-detail record matches
     * all supplied filter dimensions.  Every filter is nullable; when null the
     * condition is skipped so the same query handles partial filter sets.
     *
     * <p>This query touches only {@code emp_job_detail} (indexed on emp_no,
     * branch_id, department_fk) and the four small lookup / category tables —
     * typically completes in < 5 ms even for a thousand employees.
     *
     * <p>The returned list feeds directly into
     * {@code EmpAttendDailySummaryRepository.findReportRowsByEmpNosAndDateRange}
     * via an {@code IN} clause on the indexed {@code emp_no} + {@code attend_date}
     * composite index, which is Step 2 of the optimized fetch.
     */
    @Query("SELECT j.employee.empNo FROM EmpJobDetail j " +
           "WHERE (:branchId      IS NULL OR j.branch.branchId          = :branchId) " +
           "AND   (:categoryName  IS NULL OR j.salaryCategory.categoryName = :categoryName) " +
           "AND   (:divisionId    IS NULL OR j.division.lookupId        = :divisionId) " +
           "AND   (:departmentId  IS NULL OR j.department.lookupId      = :departmentId)")
    List<String> findEmpNosForWorkValidation(
            @Param("branchId")      Integer branchId,
            @Param("categoryName")  String categoryName,
            @Param("divisionId")    Integer divisionId,
            @Param("departmentId")  Integer departmentId);

    @Query("SELECT j.employee.empNo FROM EmpJobDetail j " +
           "WHERE (:branchId      IS NULL OR j.branch.branchId          = :branchId) " +
           "AND   (:categoryId    IS NULL OR j.salaryCategory.id        = :categoryId) " +
           "AND   (:divisionId    IS NULL OR j.division.lookupId        = :divisionId) " +
           "AND   (:departmentId  IS NULL OR j.department.lookupId      = :departmentId) " +
           "AND   (:designationId IS NULL OR j.designation.lookupId     = :designationId) " +
           "AND   (:searchPattern = '' OR LOWER(j.employee.empNo) LIKE :searchPattern " +
           "       OR LOWER(j.employee.empName) LIKE :searchPattern)")
    List<String> findQualifyingEmpNos(
            @Param("branchId")      Integer branchId,
            @Param("categoryId")    Integer categoryId,
            @Param("divisionId")    Integer divisionId,
            @Param("departmentId")  Integer departmentId,
            @Param("designationId") Integer designationId,
            @Param("searchPattern") String searchPattern);

}
