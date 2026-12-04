package com.jeevantech.payroll.dto.response.report;

import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Data behind the six monthly payroll documents. The screen, PDFs and Excel files all use this. */
@Value
@Builder
public class PayrollDocumentsResponse {

    String payMonth;
    /** e.g. "November-2026", as printed in every document title. */
    String payMonthLabel;
    String companyName;
    /** IFSC bank prefix treated as the company's own bank (Transfer); every other bank goes by NEFT. */
    String transferIfscPrefix;
    int standardWorkingDays;
    boolean hasDraft;

    List<RunOption> runs;

    /** Company accounts salary can be paid from, and the one these documents are built for. */
    List<CompanyAccount> companyAccounts;
    Integer companyBankAccountId;
    /** Salary payments already recorded for the month, with the accounts as they were when recorded. */
    List<PaidRow> paid;

    BankSheet neft;
    BankSheet transfer;
    /** Everyone with pay due and no usable primary bank account. */
    CashSheet cash;
    List<EsiRow> esiRows;
    List<PfRow> pfRows;
    PfAbstract pfAbstract;
    EsiAbstract esiAbstract;

    /** Everything that was left out of a document, or that needs checking before it is uploaded. */
    List<Issue> issues;

    @Value
    @Builder
    public static class RunOption {
        Long runId;
        String runType;
        String status;
        Integer attemptNo;
        String remarks;
    }

    @Value
    @Builder
    public static class BankSheet {
        List<BankRow> rows;
        long total;
    }

    @Value
    @Builder(toBuilder = true)
    public static class BankRow {
        int serialNo;
        String empNo;
        String receiver;
        String city;
        String accountNumber;
        long payment;
        String ifscCode;
        String bankName;
        String mailId;
        boolean draft;
        /** A salary payment for this month is already recorded for the employee. */
        boolean paid;
    }

    @Value
    @Builder
    public static class CashSheet {
        List<CashRow> rows;
        long total;
    }

    @Value
    @Builder(toBuilder = true)
    public static class CashRow {
        int serialNo;
        String empNo;
        String empName;
        long amount;
        /** Why this employee is not in a bank file. */
        String reason;
        boolean draft;
        boolean paid;
    }

    @Value
    @Builder
    public static class CompanyAccount {
        Integer bankAccountId;
        String bankName;
        String accountNumber;
        String ifscCode;
        String purpose;
    }

    @Value
    @Builder
    public static class PaidRow {
        String empNo;
        String empName;
        /** NEFT, TRANSFER or CASH; empty when the payment was saved from Payment Distribution. */
        String paymentMode;
        BigDecimal amount;
        LocalDate paidDate;
        String status;
        String accountNumber;
        String ifscCode;
        String bankName;
        String companyBankName;
        String companyAccountNumber;
        String companyIfscCode;
    }

    @Value
    @Builder(toBuilder = true)
    public static class EsiRow {
        int serialNo;
        String empNo;
        String esiNo;
        String insuredPerson;
        long paidDays;
        long totalWages;
        int reason;
        /** dd/MM/yyyy, blank unless the employee left in the month. */
        String lastWorkingDay;
        long employeeContribution;
        boolean draft;
    }

    @Value
    @Builder
    public static class PfRow {
        String empNo;
        String uan;
        String memberName;
        long grossWages;
        long epfWages;
        long epsWages;
        long edliWages;
        long employeeContribution;
        long epsContribution;
        long epfDifference;
        long ncpDays;
        long refund;
        /** The ECR upload line, fields joined by {@code #~#}. */
        String ecrLine;
        boolean draft;
    }

    @Value
    @Builder
    public static class PfAbstract {
        long pfGrossPay;
        int persons;
        long employeeContribution;
        long pensionContribution;
        long employerContribution;
        long adminCharges;
        long edliCharges;
        long edliAdminCharges;
        long total;
    }

    @Value
    @Builder
    public static class EsiAbstract {
        long esiGrossPay;
        int persons;
        long employeeContribution;
        long employerContribution;
        long total;
    }

    @Value
    @Builder
    public static class Issue {
        /** PAID_AMOUNT_DIFFERS, NOTHING_TO_PAY, NO_UAN, NO_ESI_NO, NO_PF_WAGES, NO_NORMS */
        String type;
        String empNo;
        String empName;
        BigDecimal amount;
        String message;
    }
}
