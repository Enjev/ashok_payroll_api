package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpManualPunchRequest;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmpManualPunchRequestRepository extends JpaRepository<EmpManualPunchRequest, Long> {

    @EntityGraph(attributePaths = {
            "employee",
            "employee.jobDetail",
            "employee.jobDetail.branch",
            "employee.jobDetail.department",
            "shift",
            // Inverse-side @OneToOne on EmpMaster: without these Hibernate issues two extra
            // SELECTs per employee (see EmpWorkerGradePromotionRepository).
            "employee.fitnessDetail",
            "employee.benefitDetail"
    })
    Optional<EmpManualPunchRequest> findById(Long id);

    /**
     * Row-locked read for approve/reject. Two approvers clicking at once must not both apply
     * the same entry — the second waits, then sees the request is no longer PENDING.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM EmpManualPunchRequest r WHERE r.id = :id")
    Optional<EmpManualPunchRequest> findByIdForUpdate(@Param("id") Long id);

    boolean existsByEmployee_EmpNoAndAttendDateAndStatus(String empNo, LocalDate attendDate, String status);

    List<EmpManualPunchRequest> findByEmployee_EmpNoAndAttendDateOrderByCreatedDateTimeDesc(String empNo, LocalDate attendDate);

    @EntityGraph(attributePaths = {
            "employee",
            "employee.jobDetail",
            "employee.jobDetail.branch",
            "employee.jobDetail.department",
            "shift",
            "employee.fitnessDetail",
            "employee.benefitDetail"
    })
    @Query("SELECT r FROM EmpManualPunchRequest r " +
           "JOIN r.employee e " +
           "LEFT JOIN e.jobDetail jd " +
           "WHERE (:status IS NULL OR :status = '' OR " +
           // 'DECIDED' is the history view: requests somebody has actually approved or rejected.
           "      (:status = 'DECIDED' AND r.status IN ('APPROVED', 'REJECTED')) OR " +
           "      (r.status = :status)) " +
           "AND (:empNo IS NULL OR :empNo = '' OR e.empNo = :empNo) " +
           "AND (:branchId IS NULL OR jd.branch.branchId = :branchId) " +
           "AND (:departmentId IS NULL OR jd.department.lookupId = :departmentId) " +
           // COALESCE rather than ":fromDate IS NULL": PostgreSQL cannot type a bare null
           // parameter ("could not determine data type"); here it takes the column's type.
           "AND r.attendDate >= COALESCE(:fromDate, r.attendDate) " +
           "AND r.attendDate <= COALESCE(:toDate, r.attendDate) " +
           "AND (:search IS NULL OR :search = '' OR " +
           "     LOWER(e.empNo) LIKE LOWER(CONCAT('%', :search, '%')) OR " +
           "     LOWER(e.empName) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<EmpManualPunchRequest> searchRequests(
            @Param("search") String search,
            @Param("status") String status,
            @Param("empNo") String empNo,
            @Param("branchId") Integer branchId,
            @Param("departmentId") Integer departmentId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            Pageable pageable);

    long countByStatus(String status);
}
