package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterHoliday;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface MasterHolidayRepository extends JpaRepository<MasterHoliday, Integer> {

    List<MasterHoliday> findByBranchBranchId(Integer branchId);

    List<MasterHoliday> findByBranchBranchIdAndIsActiveTrue(Integer branchId);

    @Query("SELECT h FROM MasterHoliday h WHERE h.branch.branchId = :branchId AND h.holidayDate BETWEEN :startDate AND :endDate AND h.isActive = true")
    List<MasterHoliday> findByBranchAndDateRange(
            @Param("branchId") Integer branchId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @Query("SELECT h FROM MasterHoliday h WHERE h.branch.branchId = :branchId AND YEAR(h.holidayDate) = :year AND h.isActive = true")
    List<MasterHoliday> findByBranchAndYear(@Param("branchId") Integer branchId, @Param("year") Integer year);

    @Query("SELECT h FROM MasterHoliday h WHERE " +
           "h.branch.branchId = :branchId " +
           "AND YEAR(h.holidayDate) = :year " +
           "AND (:month IS NULL OR MONTH(h.holidayDate) = :month) " +
           "AND (CAST(:search AS text) IS NULL OR LOWER(h.holidayName) LIKE LOWER(CONCAT('%', CAST(:search AS text), '%'))) " +
           "AND h.isActive = true")
    List<MasterHoliday> filterHolidays(
            @Param("branchId") Integer branchId,
            @Param("year") Integer year,
            @Param("month") Integer month,
            @Param("search") String search);

    Optional<MasterHoliday> findByBranchBranchIdAndHolidayDate(Integer branchId, LocalDate holidayDate);

    boolean existsByBranchBranchIdAndHolidayDate(Integer branchId, LocalDate holidayDate);

    @Query("SELECT CASE WHEN COUNT(h) > 0 THEN true ELSE false END FROM MasterHoliday h WHERE h.branch.branchId = :branchId AND h.holidayDate = :date AND h.isActive = true")
    boolean isHoliday(@Param("branchId") Integer branchId, @Param("date") LocalDate date);

    /**
     * Find restricted holidays for a branch (optional holidays employees can swap)
     */
    List<MasterHoliday> findByBranchBranchIdAndIsRestrictedHolidayTrueAndIsActiveTrue(Integer branchId);

    /**
     * Find restricted holidays for a branch in a specific year
     */
    @Query("SELECT h FROM MasterHoliday h WHERE h.branch.branchId = :branchId AND YEAR(h.holidayDate) = :year AND h.isRestrictedHoliday = true AND h.isActive = true")
    List<MasterHoliday> findRestrictedHolidaysByBranchAndYear(@Param("branchId") Integer branchId, @Param("year") Integer year);

    /**
     * Find non-restricted (mandatory) holidays for a branch in a specific year
     */
    @Query("SELECT h FROM MasterHoliday h WHERE h.branch.branchId = :branchId AND YEAR(h.holidayDate) = :year AND h.isRestrictedHoliday = false AND h.isActive = true")
    List<MasterHoliday> findMandatoryHolidaysByBranchAndYear(@Param("branchId") Integer branchId, @Param("year") Integer year);

    /**
     * Check if a specific date is a restricted holiday
     */
    @Query("SELECT CASE WHEN COUNT(h) > 0 THEN true ELSE false END FROM MasterHoliday h WHERE h.branch.branchId = :branchId AND h.holidayDate = :date AND h.isRestrictedHoliday = true AND h.isActive = true")
    boolean isRestrictedHoliday(@Param("branchId") Integer branchId, @Param("date") LocalDate date);
}

