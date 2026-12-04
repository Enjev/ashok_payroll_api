package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.request.salary.PayrollPaymentRequest;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.BankRow;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.CashRow;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.CompanyAccount;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.entity.salary.PaymentDistribution;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.salary.PaymentDistributionRepository;
import com.jeevantech.payroll.repository.salary.PayrollDocumentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Records the salary shown on the payroll documents in Payment Distribution, keeping both the company
 * account it left and the employee account it reached. Anyone already recorded for the month is left
 * as they are.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayrollPaymentService {

    private static final String SALARY = "SALARY";

    private final PayrollDocumentService documentService;
    private final PayrollDocumentRepository documentRepository;
    private final PaymentDistributionRepository paymentRepository;
    private final EmpMasterRepository employeeRepository;
    private final MasterCompanyRepository companyRepository;

    private record Due(String empNo, String name, long amount, String mode,
                       String accountNumber, String ifsc, String bankName) { }

    @Transactional
    public int markPaid(PayrollPaymentRequest request) {
        // A day of slack: the server clock may still be on yesterday for someone paying today.
        if (request.getPaidDate().isAfter(LocalDate.now().plusDays(1))) {
            throw new ValidationException("The paid date cannot be in the future");
        }
        // Unpublished figures are never recorded as paid.
        PayrollDocumentsResponse data = documentService.build(request.getPayMonth(), request.getRunId(),
                request.getBranchId(), false, null, request.getCompanyBankAccountId());
        CompanyAccount from = data.getCompanyAccounts().stream()
                .filter(a -> request.getCompanyBankAccountId().equals(a.getBankAccountId()))
                .findFirst()
                .orElseThrow(() -> new ValidationException("Choose an active company bank account"));

        List<Due> due = due(data, request);
        if (due.isEmpty()) {
            throw new ValidationException("There is nothing left to record for the payment types chosen");
        }
        long total = due.stream().mapToLong(Due::amount).sum();
        if (due.size() != request.getExpectedCount() || total != request.getExpectedTotal()) {
            throw new ValidationException("The figures have changed since you opened this page. "
                    + "Refresh, check them and try again.");
        }
        if (request.getRunId() != null) {
            requireWholeMonthPay(request, due);
        }

        Map<String, Object[]> labels = new HashMap<>();
        for (Object[] l : documentRepository.jobLabels(due.stream().map(Due::empNo).toList())) {
            labels.put((String) l[0], l);
        }
        MasterCompany company = companyRepository.findByIsActiveTrue().stream()
                .min(Comparator.comparing(MasterCompany::getCompanyId)).orElse(null);

        List<PaymentDistribution> records = new ArrayList<>(due.size());
        for (Due d : due) {
            Object[] label = labels.getOrDefault(d.empNo(), new Object[5]);
            boolean cash = "CASH".equals(d.mode());
            records.add(PaymentDistribution.builder()
                    .employee(employeeRepository.getReferenceById(d.empNo()))
                    .empName(d.name())
                    .salaryCategory((String) label[1])
                    .branchName((String) label[2])
                    .divisionName((String) label[3])
                    .departmentName((String) label[4])
                    .earningsType(SALARY)
                    .earningPeriod(request.getPayMonth())
                    .paidDate(request.getPaidDate())
                    .paidAmount(BigDecimal.valueOf(d.amount()))
                    .paymentMode(d.mode())
                    .bankAcNo(d.accountNumber())
                    .ifscCode(d.ifsc())
                    .bankName(d.bankName())
                    .companyId(company == null ? null : company.getCompanyId().longValue())
                    .companyName(company == null ? null : company.getCompanyName())
                    // Cash does not leave a bank account.
                    .companyBankAccountId(cash ? null : from.getBankAccountId().longValue())
                    .companyBankName(cash ? null : from.getBankName())
                    .companyBankAcNo(cash ? null : from.getAccountNumber())
                    .companyBankIfsc(cash ? null : from.getIfscCode())
                    .status("PAID")
                    .remarks("Recorded from Payroll Documents")
                    .build());
        }
        paymentRepository.saveAll(records);
        log.info("Recorded {} salary payments for {} from Payroll Documents", records.size(), request.getPayMonth());
        return records.size();
    }

    private static List<Due> due(PayrollDocumentsResponse data, PayrollPaymentRequest request) {
        List<Due> due = new ArrayList<>();
        if (request.getModes().contains("NEFT")) bank(due, data.getNeft().getRows(), "NEFT");
        if (request.getModes().contains("TRANSFER")) bank(due, data.getTransfer().getRows(), "TRANSFER");
        if (request.getModes().contains("CASH")) {
            for (CashRow r : data.getCash().getRows()) {
                if (!r.isPaid()) {
                    due.add(new Due(r.getEmpNo(), r.getEmpName(), r.getAmount(), "CASH", null, null, null));
                }
            }
        }
        return due;
    }

    private static void bank(List<Due> due, List<BankRow> rows, String mode) {
        for (BankRow r : rows) {
            if (!r.isPaid()) {
                due.add(new Due(r.getEmpNo(), r.getReceiver(), r.getPayment(), mode,
                        r.getAccountNumber(), r.getIfscCode(), r.getBankName()));
            }
        }
    }

    /**
     * A month holds one salary payment per employee. Recording one run's share for someone paid in
     * several runs would make the rest look settled.
     */
    private void requireWholeMonthPay(PayrollPaymentRequest request, List<Due> due) {
        PayrollDocumentsResponse month = documentService.build(request.getPayMonth(), null,
                request.getBranchId(), false, null, request.getCompanyBankAccountId());
        Map<String, Long> wholeMonth = new HashMap<>();
        month.getNeft().getRows().forEach(r -> wholeMonth.put(r.getEmpNo(), r.getPayment()));
        month.getTransfer().getRows().forEach(r -> wholeMonth.put(r.getEmpNo(), r.getPayment()));
        month.getCash().getRows().forEach(r -> wholeMonth.put(r.getEmpNo(), r.getAmount()));
        String split = due.stream()
                .filter(d -> wholeMonth.getOrDefault(d.empNo(), 0L) != d.amount())
                .map(Due::empNo)
                .limit(10)
                .collect(Collectors.joining(", "));
        if (!split.isEmpty()) {
            throw new ValidationException("These employees have pay in more than one run this month: " + split
                    + ". Choose all runs of the month and mark them as paid there.");
        }
    }
}
