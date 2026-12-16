package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.salary.EmpLoan;
import com.jeevantech.payroll.entity.salary.EmpLoanRepayment;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.salary.EmpLoanRepaymentRepository;
import com.jeevantech.payroll.repository.salary.EmpLoanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Service managing Employee Loans and Repayment Schedules.
 *
 * <p>Instalments are deducted by payroll: the salary calculation adds the pending instalment for the
 * pay month to the employee's deductions (SalaryCalculationService), and publishing the run marks
 * those instalments PAID ({@link #markInstalmentsPaid}). Recalling the run puts them back
 * ({@link #restoreInstalments}). This replaces the earlier arrangement in which EMIs were tracked
 * only here and never deducted; the product owner decided they should come out of salary.</p>
 *
 * <p>Only the instalment for the month being paid is deducted. Older instalments that are still
 * PENDING from before this was switched on stay pending for HR to settle with a manual repayment,
 * so enabling this never produces a surprise multi-month deduction.</p>
 */
@Service
@RequiredArgsConstructor
public class SalaryLoanService {

    private final EmpLoanRepository loanRepository;
    private final EmpLoanRepaymentRepository repaymentRepository;
    private final EmpMasterRepository empMasterRepository;
    private final MasterCommonLookupRepository lookupRepository;
    private final MasterBranchRepository branchRepository;
    private final com.jeevantech.payroll.service.process.PayrollPrerequisiteGuard prerequisiteGuard;

    @Transactional(readOnly = true)
    public Page<Map<String, Object>> list(String empNo, String status, Pageable pageable) {
        Specification<EmpLoan> spec = (root, q, cb) -> {
            var p = cb.conjunction();
            if (empNo != null && !empNo.isBlank()) {
                p = cb.and(p, cb.equal(root.join("employee").get("empNo"), empNo.trim()));
            }
            if (status != null && !status.isBlank()) {
                p = cb.and(p, cb.equal(root.get("status"), status.trim()));
            }
            return p;
        };
        return loanRepository.findAll(spec, pageable).map(this::toLoanMap);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> get(Long id) {
        return loanRepository.findById(id).map(this::toLoanMap)
                .orElseThrow(() -> new com.jeevantech.payroll.exception.ResourceNotFoundException("Loan", "id", id));
    }

    @Transactional
    public Map<String, Object> create(String empNo, Integer loanTypeLookupId, Integer branchId,
                                        BigDecimal principal, java.time.LocalDate sanctionedDate,
                                        int totalInstallments, BigDecimal emiAmount,
                                        BigDecimal interestRate, String remarks,
                                        String firstPayMonth) {
        EmpMaster emp = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", empNo));
        MasterCommonLookup type = lookupRepository.findById(loanTypeLookupId)
                .orElseThrow(() -> new ResourceNotFoundException("Lookup", "id", loanTypeLookupId));
        if (!"LOAN_TYPE".equals(type.getCategoryCode())) {
            throw new ValidationException("lookup must be category LOAN_TYPE");
        }
        MasterBranch branch = null;
        if (branchId != null) {
            branch = branchRepository.findById(branchId)
                    .orElseThrow(() -> new ResourceNotFoundException("Branch", "id", branchId));
        }
        YearMonth ym = firstPayMonth != null && !firstPayMonth.isBlank()
                ? YearMonth.parse(firstPayMonth)
                : YearMonth.now();
        // An instalment added to a month already run would never come out of that salary.
        for (int i = 0; i < totalInstallments; i++) {
            prerequisiteGuard.assertNotInPayrollRun(ym.plusMonths(i).toString(), List.of(empNo), "loan instalments");
        }

        EmpLoan loan = EmpLoan.builder()
                .employee(emp)
                .loanType(type)
                .branch(branch)
                .principal(principal)
                .sanctionedDate(sanctionedDate)
                .totalInstallments(totalInstallments)
                .emiAmount(emiAmount)
                .interestRate(interestRate != null ? interestRate : BigDecimal.ZERO)
                .outstandingBalance(principal)
                .status("ACTIVE")
                .sanctionRemarks(remarks)
                .build();
        loan = loanRepository.save(loan);

        BigDecimal outstanding = principal;
        for (int i = 0; i < totalInstallments; i++) {
            YearMonth m = ym.plusMonths(i);
            BigDecimal interest = outstanding.multiply(loan.getInterestRate())
                    .divide(BigDecimal.valueOf(100), 8, RoundingMode.HALF_UP)
                    .divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
            BigDecimal principalPart = emiAmount.subtract(interest).max(BigDecimal.ZERO);
            outstanding = outstanding.subtract(principalPart).max(BigDecimal.ZERO);
            EmpLoanRepayment r = EmpLoanRepayment.builder()
                    .loan(loan)
                    .payMonth(m.toString())
                    .emiAmount(emiAmount)
                    .principalPaid(principalPart)
                    .interestPaid(interest)
                    .outstandingAfter(outstanding)
                    .status("PENDING")
                    .build();
            loan.getRepayments().add(r);
        }
        loan = loanRepository.save(loan);
        return toLoanMap(loan);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> schedule(Long loanId) {
        loanRepository.findById(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Loan", "id", loanId));
        return repaymentRepository.findByLoan_IdOrderByPayMonthAsc(loanId).stream()
                .map(this::toRepaymentMap)
                .collect(Collectors.toList());
    }

    @Transactional
    public Map<String, Object> closeLoan(Long loanId) {
        EmpLoan loan = loanRepository.findById(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Loan", "id", loanId));
        assertInstalmentsNotInOpenRun(loan);
        loan.setStatus("CLOSED");
        return toLoanMap(loanRepository.save(loan));
    }

    @Transactional
    public Map<String, Object> recordManualRepayment(Long loanId, String type, BigDecimal amount, String strategy, String remarks, java.time.LocalDate paymentDate) {
        EmpLoan loan = loanRepository.findById(loanId)
                .orElseThrow(() -> new ResourceNotFoundException("Loan", "id", loanId));

        if ("CLOSED".equals(loan.getStatus()) || "REPAID".equals(loan.getStatus())) {
            throw new ValidationException("Cannot repay a closed loan.");
        }
        assertInstalmentsNotInOpenRun(loan);

        List<EmpLoanRepayment> pendingRepayments = loan.getRepayments().stream()
                .filter(r -> "PENDING".equals(r.getStatus()))
                .sorted((a, b) -> a.getPayMonth().compareTo(b.getPayMonth()))
                .collect(Collectors.toList());

        if ("PRE_PAYMENT".equals(type)) {
            if (pendingRepayments.isEmpty()) throw new ValidationException("No pending installments to prepay.");
            EmpLoanRepayment earliest = pendingRepayments.get(0);
            earliest.setStatus("PAID");
            earliest.setPaymentDate(paymentDate);
            if (amount != null && amount.compareTo(BigDecimal.ZERO) > 0) {
                earliest.setEmiAmount(amount);
                earliest.setPrincipalPaid(amount.subtract(earliest.getInterestPaid()).max(BigDecimal.ZERO));
            } else {
                earliest.setPrincipalPaid(earliest.getEmiAmount().subtract(earliest.getInterestPaid()).max(BigDecimal.ZERO));
            }
            loan.setOutstandingBalance(loan.getOutstandingBalance().subtract(earliest.getPrincipalPaid()).max(BigDecimal.ZERO));
            if (loan.getOutstandingBalance().compareTo(BigDecimal.ZERO) <= 0) {
                loan.setStatus("CLOSED");
            }
        } else if ("FULL_CLOSURE".equals(type)) {
            BigDecimal closureAmount = (amount != null && amount.compareTo(BigDecimal.ZERO) > 0) ? amount : loan.getOutstandingBalance();
            
            EmpLoanRepayment closureRecord = EmpLoanRepayment.builder()
                    .loan(loan)
                    .payMonth(paymentDate != null ? java.time.YearMonth.from(paymentDate).toString() : java.time.YearMonth.now().toString())
                    .emiAmount(closureAmount)
                    .principalPaid(closureAmount)
                    .interestPaid(BigDecimal.ZERO)
                    .outstandingAfter(BigDecimal.ZERO)
                    .status("PAID")
                    .paymentDate(paymentDate)
                    .build();
            loan.getRepayments().add(closureRecord);
            
            loan.setOutstandingBalance(BigDecimal.ZERO);
            loan.setStatus("CLOSED");
            for (EmpLoanRepayment r : pendingRepayments) {
                r.setStatus("CANCELLED");
            }
        } else if ("PART_PAYMENT".equals(type)) {
            if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
                throw new ValidationException("Invalid part payment amount");
            }
            
            BigDecimal newOutstanding = loan.getOutstandingBalance().subtract(amount).max(BigDecimal.ZERO);
            
            EmpLoanRepayment partPaymentRecord = EmpLoanRepayment.builder()
                    .loan(loan)
                    .payMonth(paymentDate != null ? java.time.YearMonth.from(paymentDate).toString() : java.time.YearMonth.now().toString())
                    .emiAmount(amount)
                    .principalPaid(amount)
                    .interestPaid(BigDecimal.ZERO)
                    .outstandingAfter(newOutstanding)
                    .status("PAID")
                    .paymentDate(paymentDate)
                    .build();
            loan.getRepayments().add(partPaymentRecord);

            loan.setOutstandingBalance(newOutstanding);
            if (loan.getOutstandingBalance().compareTo(BigDecimal.ZERO) <= 0) {
                loan.setStatus("CLOSED");
                for (EmpLoanRepayment r : pendingRepayments) {
                    r.setStatus("CANCELLED");
                }
            } else {
                loan.getRepayments().removeAll(pendingRepayments);
                YearMonth ym = pendingRepayments.isEmpty() ? YearMonth.now().plusMonths(1) : YearMonth.parse(pendingRepayments.get(0).getPayMonth());
                BigDecimal outstanding = loan.getOutstandingBalance();

                int newInstallmentCount = 0;
                BigDecimal newEmiAmount = BigDecimal.ZERO;

                if ("REDUCE_TENURE".equals(strategy)) {
                    newEmiAmount = loan.getEmiAmount();
                    newInstallmentCount = outstanding.divide(newEmiAmount, 0, RoundingMode.CEILING).intValue();
                    if (newInstallmentCount == 0) newInstallmentCount = 1;
                } else if ("REDUCE_EMI".equals(strategy)) {
                    newInstallmentCount = pendingRepayments.size();
                    if (newInstallmentCount == 0) newInstallmentCount = 1;
                    newEmiAmount = outstanding.divide(BigDecimal.valueOf(newInstallmentCount), 2, RoundingMode.HALF_UP);
                    BigDecimal interest = outstanding.multiply(loan.getInterestRate())
                            .divide(BigDecimal.valueOf(100), 8, RoundingMode.HALF_UP)
                            .divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
                    newEmiAmount = newEmiAmount.add(interest);
                    loan.setEmiAmount(newEmiAmount);
                } else {
                    throw new ValidationException("Invalid part payment strategy");
                }

                for (int i = 0; i < newInstallmentCount; i++) {
                    YearMonth m = ym.plusMonths(i);
                    BigDecimal interest = outstanding.multiply(loan.getInterestRate())
                            .divide(BigDecimal.valueOf(100), 8, RoundingMode.HALF_UP)
                            .divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
                    BigDecimal principalPart = newEmiAmount.subtract(interest).max(BigDecimal.ZERO);
                    if (principalPart.compareTo(outstanding) > 0) {
                        principalPart = outstanding;
                        newEmiAmount = principalPart.add(interest);
                    }
                    outstanding = outstanding.subtract(principalPart).max(BigDecimal.ZERO);
                    EmpLoanRepayment r = EmpLoanRepayment.builder()
                            .loan(loan)
                            .payMonth(m.toString())
                            .emiAmount(newEmiAmount)
                            .principalPaid(principalPart)
                            .interestPaid(interest)
                            .outstandingAfter(outstanding)
                            .status("PENDING")
                            .build();
                    loan.getRepayments().add(r);
                }
            }
        } else {
            throw new ValidationException("Invalid payment type");
        }

        return toLoanMap(loanRepository.save(loan));
    }

    /** A pending instalment already deducted by an unpublished run must stay as the run saw it. */
    private void assertInstalmentsNotInOpenRun(EmpLoan loan) {
        String empNo = loan.getEmployee().getEmpNo();
        loan.getRepayments().stream()
                .filter(r -> "PENDING".equals(r.getStatus()))
                .map(EmpLoanRepayment::getPayMonth)
                .distinct()
                .forEach(m -> prerequisiteGuard.assertNotInUnpublishedRun(m, empNo, "loan repayments"));
    }

    /**
     * Mark the pay month's pending instalments of the given employees as paid by a published run.
     * Reduces the loan balance by the principal part and closes a loan whose last instalment this was.
     *
     * @return the number of instalments marked paid
     */
    @Transactional
    public int markInstalmentsPaid(java.util.Collection<String> empNos, String payMonth, Long runId,
                                   java.time.LocalDate paidOn) {
        if (empNos == null || empNos.isEmpty()) return 0;
        List<EmpLoanRepayment> due = repaymentRepository.findDueForPayroll(empNos, payMonth);
        for (EmpLoanRepayment r : due) {
            EmpLoan loan = r.getLoan();
            r.setStatus("PAID");
            r.setPaymentDate(paidOn);
            r.setPayrollRunId(runId);
            BigDecimal principal = r.getPrincipalPaid() != null ? r.getPrincipalPaid() : BigDecimal.ZERO;
            loan.setOutstandingBalance(nzBal(loan).subtract(principal).max(BigDecimal.ZERO));
            boolean nothingPending = loan.getRepayments().stream()
                    .noneMatch(x -> x != r && "PENDING".equals(x.getStatus()));
            if (nothingPending || loan.getOutstandingBalance().signum() <= 0) {
                loan.setStatus("CLOSED");
            }
            loanRepository.save(loan);
        }
        return due.size();
    }

    /**
     * Undo {@link #markInstalmentsPaid} for a recalled run: the instalments go back to PENDING, the
     * principal is added back to the balance and a loan that the run had closed becomes ACTIVE again.
     */
    @Transactional
    public int restoreInstalments(Long runId) {
        List<EmpLoanRepayment> paid = repaymentRepository.findByPayrollRunId(runId);
        for (EmpLoanRepayment r : paid) {
            EmpLoan loan = r.getLoan();
            r.setStatus("PENDING");
            r.setPaymentDate(null);
            r.setPayrollRunId(null);
            BigDecimal principal = r.getPrincipalPaid() != null ? r.getPrincipalPaid() : BigDecimal.ZERO;
            loan.setOutstandingBalance(nzBal(loan).add(principal));
            if ("CLOSED".equals(loan.getStatus())) {
                loan.setStatus("ACTIVE");
            }
            loanRepository.save(loan);
        }
        return paid.size();
    }

    private static BigDecimal nzBal(EmpLoan loan) {
        return loan.getOutstandingBalance() != null ? loan.getOutstandingBalance() : BigDecimal.ZERO;
    }

    private Map<String, Object> toLoanMap(EmpLoan loan) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", loan.getId());
        m.put("empNo", loan.getEmployee().getEmpNo());
        m.put("empName", loan.getEmployee().getEmpName());
        m.put("loanType", loan.getLoanType().getLookupValue());
        m.put("principal", loan.getPrincipal());
        m.put("emiAmount", loan.getEmiAmount());
        m.put("totalInstallments", loan.getTotalInstallments());
        m.put("status", loan.getStatus());
        m.put("outstandingBalance", loan.getOutstandingBalance());
        m.put("sanctionedDate", loan.getSanctionedDate());
        return m;
    }

    private Map<String, Object> toRepaymentMap(EmpLoanRepayment r) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", r.getId());
        m.put("payMonth", r.getPayMonth());
        m.put("emiAmount", r.getEmiAmount());
        m.put("principalPaid", r.getPrincipalPaid());
        m.put("interestPaid", r.getInterestPaid());
        m.put("outstandingAfter", r.getOutstandingAfter());
        m.put("status", r.getStatus());
        return m;
    }
}
