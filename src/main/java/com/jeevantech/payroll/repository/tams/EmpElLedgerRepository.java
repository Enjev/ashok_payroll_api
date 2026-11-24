package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpElLedger;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EmpElLedgerRepository extends JpaRepository<EmpElLedger, Long> {

    Optional<EmpElLedger> findByEmployee_EmpNoAndLedgerYearAndLedgerMonth(String empNo, int year, int month);

    /** Every row for the employee, oldest first — the order a rebuild must walk. */
    @Query("SELECT l FROM EmpElLedger l WHERE l.employee.empNo = :empNo " +
           "ORDER BY l.ledgerYear ASC, l.ledgerMonth ASC")
    List<EmpElLedger> findAllForEmployee(@Param("empNo") String empNo);

    @Query("SELECT l FROM EmpElLedger l WHERE l.employee.empNo = :empNo AND l.ledgerYear = :year " +
           "ORDER BY l.ledgerMonth ASC")
    List<EmpElLedger> findForEmployeeAndYear(@Param("empNo") String empNo, @Param("year") int year);

    /** Rows strictly after the given month. */
    @Query("SELECT l FROM EmpElLedger l WHERE l.employee.empNo = :empNo " +
           "AND (l.ledgerYear * 12 + l.ledgerMonth) > :monthIndex ORDER BY l.ledgerYear, l.ledgerMonth")
    List<EmpElLedger> findAfter(@Param("empNo") String empNo, @Param("monthIndex") int monthIndex);

    /** Latest row at or before the month — the previous row for a bulk post. */
    @Query("SELECT l FROM EmpElLedger l WHERE l.employee.empNo IN :empNos " +
           "AND (l.ledgerYear * 12 + l.ledgerMonth) < :monthIndex")
    List<EmpElLedger> findBefore(@Param("empNos") Collection<String> empNos, @Param("monthIndex") int monthIndex);

    @Query("SELECT l FROM EmpElLedger l WHERE l.employee.empNo IN :empNos " +
           "AND l.ledgerYear = :year AND l.ledgerMonth = :month")
    List<EmpElLedger> findForMonth(@Param("empNos") Collection<String> empNos,
                                   @Param("year") int year, @Param("month") int month);

    /** Whole chains for many employees at once, oldest first — one query for a bulk post. */
    @Query("SELECT l FROM EmpElLedger l WHERE l.employee.empNo IN :empNos " +
           "ORDER BY l.ledgerYear ASC, l.ledgerMonth ASC")
    List<EmpElLedger> findAllForEmployees(@Param("empNos") Collection<String> empNos);
}
