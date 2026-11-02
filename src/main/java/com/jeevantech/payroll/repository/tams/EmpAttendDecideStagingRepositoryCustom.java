package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpAttendDecideStaging;

import java.time.LocalDate;
import java.util.List;

/**
 * Filtered decide queries whose WHERE clause is built from the filters actually supplied.
 *
 * The earlier form, {@code (:param IS NULL OR column = :param)} for every filter plus an OR across
 * three {@code LIKE '%x%'} columns, gives PostgreSQL one plan for every combination, and a search
 * for a single employee took about 20 seconds to return four rows.
 */
public interface EmpAttendDecideStagingRepositoryCustom {

    /** Records still awaiting a decision (PENDING or EDITED), oldest first. */
    List<EmpAttendDecideStaging> findPendingByFilters(
            LocalDate startDate, LocalDate endDate, Integer branchId, Integer divisionId,
            Integer departmentId, Integer designationId, Integer categoryId, String search);

    /** Records in any state, newest first. */
    List<EmpAttendDecideStaging> findAllByFilters(
            LocalDate startDate, LocalDate endDate, Integer branchId, Integer divisionId,
            Integer departmentId, Integer designationId, Integer categoryId, String search);

    /** Distinct [attendDate, empNo] pairs behind the history list, newest first. */
    List<Object[]> findHistoryDayKeys(
            LocalDate startDate, LocalDate endDate, Integer branchId, Integer divisionId,
            Integer departmentId, Integer designationId, Integer categoryId, String search);
}
