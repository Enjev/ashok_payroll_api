package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterShift;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MasterShiftRepository extends JpaRepository<MasterShift, Integer> {

    Optional<MasterShift> findByShiftCode(String shiftCode);

    boolean existsByShiftCode(String shiftCode);

    List<MasterShift> findByIsActiveTrue();

    List<MasterShift> findByShiftNameContainingIgnoreCase(String shiftName);
    
    /**
     * Search shifts with case-insensitive search on shift name and shift code.
     */
    @Query("SELECT s FROM MasterShift s " +
           "WHERE (:searchTerm IS NULL OR :searchTerm = '' OR " +
           "       LOWER(s.shiftName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "       LOWER(s.shiftCode) LIKE LOWER(CONCAT('%', :searchTerm, '%'))) " +
           "AND (:isActive IS NULL OR s.isActive = :isActive)")
    Page<MasterShift> searchShifts(
        @Param("searchTerm") String searchTerm,
        @Param("isActive") Boolean isActive,
        Pageable pageable
    );

    /**
     * Count active shift roster entries for this shift.
     * Used for deactivation validation.
     */
    @Query("SELECT COUNT(r) FROM EmpShiftRoster r WHERE r.shift.shiftId = :shiftId AND r.effectiveFrom <= CURRENT_DATE AND (r.effectiveTo IS NULL OR r.effectiveTo >= CURRENT_DATE)")
    long countActiveRostersByShift(@Param("shiftId") Integer shiftId);

    /**
     * Count attendance records for this shift.
     * Used for deactivation validation.
     */
    @Query("SELECT COUNT(a) FROM EmpAttendDailySummary a WHERE a.shift.shiftId = :shiftId")
    long countAttendanceByShift(@Param("shiftId") Integer shiftId);
}