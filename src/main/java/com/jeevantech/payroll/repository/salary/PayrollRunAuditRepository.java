package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.PayrollRunAudit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Append-only access to the payroll run audit trail.
 *
 * <p>There are deliberately no update or delete methods beyond what {@link JpaRepository} provides:
 * audit rows are written once and kept.</p>
 */
@Repository
public interface PayrollRunAuditRepository extends JpaRepository<PayrollRunAudit, Long> {

    /** The full trail for one run, oldest first. */
    List<PayrollRunAudit> findByRunIdOrderByActionAtAsc(Long runId);

    /** Every transition for a pay month across all attempts, newest first. */
    List<PayrollRunAudit> findByPayMonthOrderByActionAtDesc(String payMonth);
}
