package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpOvertime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.List;

/**
 * Overtime report queries whose WHERE clause is built from the filters actually supplied, instead
 * of {@code (:param IS NULL OR ...)} for each one, which leaves PostgreSQL a single plan for every
 * combination of filters.
 */
public interface EmpOvertimeRepositoryCustom {

    /** Overtime records for the report, filtered by whichever arguments are non-null. */
    Page<EmpOvertime> findByFilters(
            String search, String status, Integer divisionId, Integer departmentId, Integer designationId,
            Integer branchId, LocalDate startDate, LocalDate endDate, Pageable pageable);

    /**
     * One row per status with the record count and the summed OT minutes, for the same filters as
     * {@link #findByFilters}. Row layout: [status (String), count (Long), sum of otMinutes (Long)].
     */
    List<Object[]> summarizeByFilters(
            String search, String status, Integer divisionId, Integer departmentId, Integer designationId,
            Integer branchId, LocalDate startDate, LocalDate endDate);
}
