package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.EmpPayslip;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

/**
 * Read-only queries behind the bank, ESI and PF documents. Everything is selected as scalar rows so
 * a company-wide month does not load the employee object graph one person at a time.
 */
public interface PayrollDocumentRepository extends org.springframework.data.repository.Repository<EmpPayslip, Long> {

    /**
     * Published payslips: (empNo, empName, runId, netPay, workedDays, holidayDays, holidayWorkedDays,
     * paidLeaveDays, pfEmployee, pfBase, pfEps, pfEpf, esiEmployee, esiBase, grossEarnings, status,
     * lopDays). lopDays is the payslip's own LOP, counted only from the joining date.
     */
    @Query("""
            SELECT e.empNo, e.empName, r.id, p.netPay, p.workedDays, p.holidayDays, p.holidayWorkedDays,
                   p.paidLeaveDays, p.pfEmployee, p.pfBase, p.pfEps, p.pfEpf, p.esiEmployee, p.esiBase,
                   p.grossEarnings, p.status, p.lopDays
            FROM EmpPayslip p
              JOIN p.employee e
              LEFT JOIN p.payrollRun r
              LEFT JOIN e.jobDetail jd
            WHERE p.payMonth = :payMonth AND p.isActive = true
              AND (:runId IS NULL OR r.id = :runId)
              AND (:branchId IS NULL OR jd.branch.branchId = :branchId)
            """)
    List<Object[]> publishedRows(@Param("payMonth") String payMonth,
                                 @Param("runId") Long runId,
                                 @Param("branchId") Integer branchId);

    /** Entries of runs that are not published yet, in the same column order as {@link #publishedRows}. */
    @Query("""
            SELECT e.empNo, e.empName, r.id, en.netPay, en.workedDays, en.holidayDays, en.holidayWorkedDays,
                   en.paidLeaveDays, en.pfEmployee, en.pfBase, en.pfEps, en.pfEpf, en.esiEmployee, en.esiBase,
                   en.grossEarnings, r.status, en.lopDays
            FROM PayrollRunEntry en
              JOIN en.payrollRun r
              JOIN en.employee e
              LEFT JOIN e.jobDetail jd
            WHERE r.payMonth = :payMonth AND r.isActive = true AND en.isActive = true
              AND r.status IN ('DRAFT', 'COMPUTED', 'APPROVED', 'PUBLISHING')
              AND (:runId IS NULL OR r.id = :runId)
              AND (:branchId IS NULL OR jd.branch.branchId = :branchId)
            """)
    List<Object[]> draftRows(@Param("payMonth") String payMonth,
                             @Param("runId") Long runId,
                             @Param("branchId") Integer branchId);

    /** ESI base before the ceiling, from the run entries behind a month: (empNo, runId, esiBaseUncapped). */
    @Query("""
            SELECT e.empNo, r.id, en.esiBaseUncapped
            FROM PayrollRunEntry en
              JOIN en.payrollRun r
              JOIN en.employee e
            WHERE r.payMonth = :payMonth AND r.isActive = true AND en.isActive = true
            """)
    List<Object[]> uncappedEsiBases(@Param("payMonth") String payMonth);

    /**
     * Incentives and allowances added to a month's pay on top of the salary structure: (empNo, amount).
     * They are in the payslip gross but are not part of the gross wages reported to the PF portal.
     */
    @Query("""
            SELECT e.empNo, SUM(a.amount)
            FROM EmpAllowanceDeduction a JOIN a.employee e
            WHERE a.payMonth = :payMonth AND a.status = 'ACTIVE'
              AND UPPER(TRIM(a.variableType)) IN ('ALLOWANCE', 'INCENTIVE', 'EARNING')
            GROUP BY e.empNo
            """)
    List<Object[]> monthlyIncentives(@Param("payMonth") String payMonth);

    /** (empNo, accountNo, ifscCode, bankName, isPrimary, status, accountType, bankDetailId) */
    @Query("""
            SELECT e.empNo, b.acNo, b.ifscCode, mb.bankName, b.isPrimary, b.status, b.accountType, b.id
            FROM EmpBankDetail b
              JOIN b.employee e
              LEFT JOIN b.bank mb
            WHERE e.empNo IN :empNos
            ORDER BY b.id
            """)
    List<Object[]> bankAccounts(@Param("empNos") Collection<String> empNos);

    /** (empNo, uanNo, esiNo) */
    @Query("""
            SELECT e.empNo, b.uanNo, b.esiNo
            FROM EmpBenefitDetail b JOIN b.employee e
            WHERE e.empNo IN :empNos
            """)
    List<Object[]> statutoryNumbers(@Param("empNos") Collection<String> empNos);

    /** Employees whose last working day falls in the period: (empNo, lastWorkingDay). */
    @Query("""
            SELECT e.empNo, x.lastWorkingDay
            FROM EmpExitDetail x JOIN x.employee e
            WHERE x.lastWorkingDay BETWEEN :from AND :to
              AND (x.status IS NULL OR x.status NOT IN ('REJECTED', 'WITHDRAWN', 'PENDING_APPROVAL'))
            """)
    List<Object[]> exitsBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    /**
     * Salary payments already recorded for a month: (empNo, empName, paymentMode, paidAmount, paidDate,
     * status, bankAcNo, ifscCode, bankName, companyBankName, companyBankAcNo, companyBankIfsc)
     */
    @Query("""
            SELECT e.empNo, pd.empName, pd.paymentMode, pd.paidAmount, pd.paidDate, pd.status,
                   pd.bankAcNo, pd.ifscCode, pd.bankName,
                   pd.companyBankName, pd.companyBankAcNo, pd.companyBankIfsc
            FROM PaymentDistribution pd
              JOIN pd.employee e
              LEFT JOIN e.jobDetail jd
            WHERE pd.earningsType = 'SALARY' AND pd.earningPeriod = :payMonth
              AND (:branchId IS NULL OR jd.branch.branchId = :branchId)
            ORDER BY e.empNo
            """)
    List<Object[]> salaryPayments(@Param("payMonth") String payMonth, @Param("branchId") Integer branchId);

    /** What a payment record keeps about the job: (empNo, salaryCategory, branch, division, department). */
    @Query("""
            SELECT e.empNo, sc.categoryName, br.branchName, dv.lookupValue, dp.lookupValue
            FROM EmpMaster e
              LEFT JOIN e.jobDetail jd
              LEFT JOIN jd.salaryCategory sc
              LEFT JOIN jd.branch br
              LEFT JOIN jd.division dv
              LEFT JOIN jd.department dp
            WHERE e.empNo IN :empNos
            """)
    List<Object[]> jobLabels(@Param("empNos") Collection<String> empNos);

    /** Live runs of a month, for the payroll batch filter: (runId, runType, status, attemptNo, remarks). */
    @Query("""
            SELECT r.id, r.runType, r.status, r.attemptNo, r.remarks
            FROM PayrollRun r
            WHERE r.payMonth = :payMonth AND r.isActive = true
            ORDER BY r.id
            """)
    List<Object[]> activeRuns(@Param("payMonth") String payMonth);
}
