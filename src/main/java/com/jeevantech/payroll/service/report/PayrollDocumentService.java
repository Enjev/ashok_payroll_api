package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.BankRow;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.BankSheet;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.CashRow;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.CashSheet;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.CompanyAccount;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.EsiAbstract;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.EsiRow;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.Issue;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.PaidRow;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.PfAbstract;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.PfRow;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.RunOption;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.entity.master.MasterCompanyBankAccount;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterCompanyBankAccountRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.salary.PayrollDocumentRepository;
import com.jeevantech.payroll.service.salary.engine.BenefitNormsResolver;
import com.jeevantech.payroll.service.salary.engine.BenefitNormsSnapshot;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Builds the monthly bank (NEFT and same-bank transfer), cash payment, ESI upload, PF ECR upload and
 * PF/ESI abstract data from payroll that has already been generated. Nothing is recalculated for an
 * employee: contributions and wage bases are the ones stored on the payslip. The document rules
 * mirror the queries of the previous payroll system.
 */
@Service
@RequiredArgsConstructor
public class PayrollDocumentService {

    public static final int DEFAULT_SALARY_DAYS = 26;

    private static final DateTimeFormatter MONTH_LABEL =
            DateTimeFormatter.ofPattern("MMMM-yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ENGLISH);
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final String ECR_SEPARATOR = "#~#";

    private final PayrollDocumentRepository repository;
    private final MasterCompanyRepository companyRepository;
    private final MasterCompanyBankAccountRepository companyBankRepository;
    private final BenefitNormsResolver normsResolver;

    /** Used only when no company bank account is marked for salary. IDIB is Indian Bank. */
    @Value("${app.reports.bank.transfer-ifsc-prefix:IDIB}")
    private String defaultTransferPrefix = "IDIB";

    /** The City column, used when the company salary account has no city. */
    @Value("${app.reports.bank.city:Namakkal}")
    private String defaultCity = "Namakkal";

    /** Monthly floor on PF admin and EDLI charges, applied to the establishment total. */
    @Value("${app.reports.statutory.minimum-charge:500}")
    private long minimumCharge = 500;

    /** One employee's month: payslips of several runs in the same month are added together. */
    private static final class Person {
        String empNo;
        String name;
        boolean draft;
        boolean needsReview;
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal days = BigDecimal.ZERO;
        /** Gross wages for the PF file: the payslip gross without incentives. */
        BigDecimal gross = BigDecimal.ZERO;
        /** Loss-of-pay days from the payslip, counted from the joining date, not from the 1st. */
        BigDecimal lop = BigDecimal.ZERO;
        BigDecimal pfEmployee = BigDecimal.ZERO;
        BigDecimal pfBase = BigDecimal.ZERO;
        BigDecimal eps = BigDecimal.ZERO;
        BigDecimal epf = BigDecimal.ZERO;
        BigDecimal esiEmployee = BigDecimal.ZERO;
        BigDecimal esiBase = BigDecimal.ZERO;
        BigDecimal esiBaseUncapped = BigDecimal.ZERO;
    }

    private record Account(String number, String ifsc, String bankName) { }

    /** Where one employee's pay can go: a usable primary account, or the reason it has to be cash. */
    private record Payee(Account account, String cashReason) { }

    private static final Payee NO_ACCOUNT = new Payee(null, "No bank account");

    @Transactional(readOnly = true)
    public PayrollDocumentsResponse build(String payMonth, Long runId, Integer branchId,
                                          boolean includeDraft, Integer standardDays,
                                          Integer companyBankAccountId) {
        YearMonth ym = parseMonth(payMonth);
        int salaryDays = standardDays == null ? DEFAULT_SALARY_DAYS : standardDays;
        if (salaryDays < 1 || salaryDays > ym.lengthOfMonth()) {
            throw new ValidationException("Salary days must be between 1 and " + ym.lengthOfMonth());
        }

        Map<String, Person> people = loadPeople(payMonth, runId, branchId, includeDraft);
        List<Issue> issues = new ArrayList<>();

        MasterCompany company = companyRepository.findByIsActiveTrue().stream()
                .min(Comparator.comparing(MasterCompany::getCompanyId)).orElse(null);
        List<MasterCompanyBankAccount> companyAccounts = companyAccounts(company);
        MasterCompanyBankAccount salaryAccount = payingAccount(companyAccounts, companyBankAccountId);
        String transferPrefix = prefix(salaryAccount != null ? salaryAccount.getIfscCode() : defaultTransferPrefix);
        String city = salaryAccount != null && !blank(salaryAccount.getCity()) ? salaryAccount.getCity() : defaultCity;
        String mail = company == null || company.getEmail() == null ? "" : company.getEmail();

        Map<String, Payee> payees = people.isEmpty() ? Map.of() : payees(people.keySet());
        Map<String, String[]> numbers = new HashMap<>();
        if (!people.isEmpty()) {
            for (Object[] n : repository.statutoryNumbers(people.keySet())) {
                numbers.put(str(n[0]), new String[]{str(n[1]).trim(), str(n[2]).trim()});
            }
        }
        Map<String, LocalDate> exits = new HashMap<>();
        for (Object[] x : repository.exitsBetween(ym.atDay(1), ym.atEndOfMonth())) {
            exits.put(str(x[0]), (LocalDate) x[1]);
        }

        List<PaidRow> paid = repository.salaryPayments(payMonth, branchId).stream()
                .map(PayrollDocumentService::paidRow).toList();
        Map<String, PaidRow> paidByEmployee = new HashMap<>();
        paid.forEach(x -> paidByEmployee.put(x.getEmpNo(), x));

        BenefitNormsSnapshot pfNorms = normsResolver.pf(ym.atDay(1)).orElse(null);
        BenefitNormsSnapshot esiNorms = normsResolver.esi(ym.atDay(1)).orElse(null);

        List<BankRow> neft = new ArrayList<>();
        List<BankRow> transfer = new ArrayList<>();
        List<CashRow> cash = new ArrayList<>();
        List<EsiRow> esi = new ArrayList<>();
        List<PfRow> pf = new ArrayList<>();
        // Abstract totals cover everyone who contributed, including anyone missing a UAN or ESI number:
        // the money is still owed, and the issue list says why the upload file is short.
        long pfWages = 0, pfEe = 0, pfEps = 0, pfEpf = 0, esiWages = 0, esiEe = 0;
        int pfPersons = 0, esiPersons = 0;

        List<Person> ordered = new ArrayList<>(people.values());
        ordered.sort(Comparator.comparing((Person p) -> p.empNo, PayrollDocumentService::compareCodes));

        for (Person p : ordered) {
            long net = rupees(p.net);
            PaidRow record = paidByEmployee.get(p.empNo);
            boolean asRecorded = record != null && recorded(record);
            // Once a payment is recorded with its type, the month shows where the money actually went,
            // even if the employee's account has changed since.
            Payee payee = asRecorded ? recordedPayee(record) : payees.getOrDefault(p.empNo, NO_ACCOUNT);
            Account a = payee.account();
            if (record != null && !p.draft && rupees(record.getAmount()) != net) {
                issues.add(issue("PAID_AMOUNT_DIFFERS", p, p.net, "Recorded as paid "
                        + rupees(record.getAmount()) + " on " + record.getPaidDate().format(DAY)
                        + ", but this payroll shows " + net));
            }
            if (p.needsReview || net <= 0) {
                issues.add(issue("NOTHING_TO_PAY", p, p.net, p.needsReview
                        ? "Payslip needs review (negative net pay), so it is not in either bank file"
                        : "Net pay is zero, so there is nothing to pay"));
            } else if (a == null) {
                cash.add(CashRow.builder()
                        .empNo(p.empNo).empName(p.name).amount(net).reason(payee.cashReason()).draft(p.draft)
                        .paid(record != null)
                        .build());
            } else {
                boolean sameBank = asRecorded
                        ? "TRANSFER".equals(record.getPaymentMode())
                        : prefix(a.ifsc()).equals(transferPrefix);
                (sameBank ? transfer : neft).add(BankRow.builder()
                        .empNo(p.empNo).receiver(p.name).city(city)
                        .accountNumber(a.number()).payment(net).ifscCode(a.ifsc())
                        .bankName(a.bankName()).mailId(mail).draft(p.draft).paid(record != null)
                        .build());
            }

            String[] ids = numbers.getOrDefault(p.empNo, new String[]{"", ""});
            long paidDays = Math.min(salaryDays, rupees(p.days));

            if (p.pfEmployee.signum() > 0) {
                if (p.pfBase.signum() <= 0) {
                    issues.add(issue("NO_PF_WAGES", p, p.pfEmployee,
                            "PF was deducted but the payslip stores no PF wage base, so it is not in the PF file or abstract"));
                } else {
                    long wages = rupees(p.pfBase);
                    long[] shares = wholeRupeeShares(wages, rupees(p.pfEmployee), rupees(p.eps), rupees(p.epf),
                            pfNorms == null ? null : pfNorms.employerEps());
                    long ee = shares[0];
                    long eps = shares[1];
                    long epf = shares[2];
                    pfWages += wages;
                    pfEe += ee;
                    pfEps += eps;
                    pfEpf += epf;
                    pfPersons++;
                    if (ids[0].isEmpty()) {
                        issues.add(issue("NO_UAN", p, p.pfEmployee, "No UAN, so not in the PF upload file"));
                    } else {
                        // The PF file takes whole days only: 1.5 LOP is reported as 1, not 2.
                        pf.add(pfRow(p, ids[0], wages, ee, eps, epf,
                                p.lop.setScale(0, RoundingMode.DOWN).longValueExact()));
                    }
                }
            }

            if (p.esiEmployee.signum() > 0) {
                long wages = rupees(p.esiBase);
                esiWages += wages;
                esiEe += rupees(p.esiEmployee);
                esiPersons++;
                if (ids[1].isEmpty()) {
                    issues.add(issue("NO_ESI_NO", p, p.esiEmployee, "No ESI number, so not in the ESI upload file"));
                } else {
                    LocalDate left = exits.get(p.empNo);
                    boolean aboveCeiling = esiNorms != null && esiNorms.ceilingLimit() != null
                            && p.esiBaseUncapped.max(p.esiBase).compareTo(esiNorms.ceilingLimit()) > 0;
                    int reason = wages > 0 ? (aboveCeiling ? 4 : (left != null ? 2 : 0)) : (left != null ? 2 : 1);
                    esi.add(EsiRow.builder()
                            .empNo(p.empNo).esiNo(ids[1]).insuredPerson(p.name)
                            .paidDays(paidDays).totalWages(wages).reason(reason)
                            .lastWorkingDay(left == null ? "" : left.format(DAY))
                            .employeeContribution(rupees(p.esiEmployee)).draft(p.draft)
                            .build());
                }
            }
        }

        esi.sort(Comparator.comparing(EsiRow::getEsiNo, PayrollDocumentService::compareCodes));
        pf.sort(Comparator.comparing(PfRow::getUan, PayrollDocumentService::compareCodes));
        for (int i = 0; i < esi.size(); i++) esi.set(i, esi.get(i).toBuilder().serialNo(i + 1).build());

        if (pfPersons > 0 && pfNorms == null) {
            issues.add(Issue.builder().type("NO_NORMS")
                    .message("No PF norms are configured for this month: admin and EDLI charges show as zero").build());
        }
        if (esiPersons > 0 && esiNorms == null) {
            issues.add(Issue.builder().type("NO_NORMS")
                    .message("No ESI norms are configured for this month: the employer ESI share shows as zero").build());
        }

        return PayrollDocumentsResponse.builder()
                .payMonth(payMonth)
                .payMonthLabel(ym.format(MONTH_LABEL))
                .companyName(company == null ? "" : company.getCompanyName())
                .transferIfscPrefix(transferPrefix)
                .standardWorkingDays(salaryDays)
                .hasDraft(people.values().stream().anyMatch(p -> p.draft))
                .runs(runs(payMonth))
                .companyAccounts(companyAccounts.stream().map(x -> CompanyAccount.builder()
                        .bankAccountId(x.getBankAccountId()).bankName(x.getBankName())
                        .accountNumber(x.getAccountNumber()).ifscCode(x.getIfscCode())
                        .purpose(x.getAccountPurpose()).build()).toList())
                .companyBankAccountId(salaryAccount == null ? null : salaryAccount.getBankAccountId())
                .paid(paid)
                .neft(sheet(neft))
                .transfer(sheet(transfer))
                .cash(cashSheet(cash))
                .esiRows(esi)
                .pfRows(pf)
                .pfAbstract(pfAbstract(pfNorms, pfWages, pfPersons, pfEe, pfEps, pfEpf))
                .esiAbstract(esiAbstract(esiNorms, esiWages, esiPersons, esiEe))
                .issues(issues)
                .build();
    }

    // ── loading ──────────────────────────────────────────────────────────────────────────────────

    private Map<String, Person> loadPeople(String payMonth, Long runId, Integer branchId, boolean includeDraft) {
        Map<String, Person> people = new LinkedHashMap<>();
        Map<String, BigDecimal> uncapped = new HashMap<>();
        for (Object[] u : repository.uncappedEsiBases(payMonth)) {
            uncapped.put(str(u[0]) + "|" + u[1], dec(u[2]));
        }
        Map<String, BigDecimal> incentives = new HashMap<>();
        for (Object[] i : repository.monthlyIncentives(payMonth)) {
            incentives.put(str(i[0]), dec(i[1]));
        }
        for (Object[] row : repository.publishedRows(payMonth, runId, branchId)) {
            add(people, row, false, uncapped, incentives);
        }
        if (includeDraft) {
            Set<String> published = Set.copyOf(people.keySet());
            for (Object[] row : repository.draftRows(payMonth, runId, branchId)) {
                if (!published.contains(str(row[0]))) add(people, row, true, uncapped, incentives);
            }
        }
        return people;
    }

    private void add(Map<String, Person> people, Object[] r, boolean draft, Map<String, BigDecimal> uncapped,
                     Map<String, BigDecimal> incentives) {
        Person p = people.computeIfAbsent(str(r[0]), k -> {
            Person n = new Person();
            n.empNo = k;
            n.name = str(r[1]).trim();
            return n;
        });
        p.draft |= draft;
        p.needsReview |= "NEEDS_REVIEW".equals(str(r[15]));
        p.net = p.net.add(dec(r[3]));
        // Days present: worked (incl. on duty) + holidays, worked or not, + paid leave. Week-offs are
        // not days present. Two runs in one month describe the same calendar, so take the larger.
        p.days = p.days.max(dec(r[4]).add(dec(r[5])).add(dec(r[6])).add(dec(r[7])));
        p.pfEmployee = p.pfEmployee.add(dec(r[8]));
        p.pfBase = p.pfBase.add(dec(r[9]));
        p.eps = p.eps.add(dec(r[10]));
        p.epf = p.epf.add(dec(r[11]));
        p.esiEmployee = p.esiEmployee.add(dec(r[12]));
        p.esiBase = p.esiBase.add(dec(r[13]));
        p.gross = p.gross.add(dec(r[14]).subtract(incentives.getOrDefault(p.empNo, BigDecimal.ZERO))
                .max(BigDecimal.ZERO));
        // Same calendar in every run of the month, so take the larger, as for the days present.
        if (r.length > 16) p.lop = p.lop.max(dec(r[16]));
        p.esiBaseUncapped = p.esiBaseUncapped.add(uncapped.getOrDefault(p.empNo + "|" + r[2], BigDecimal.ZERO));
    }

    /**
     * Salary goes only to the primary account, as in Payment Distribution. Another account on the
     * employee is not used in its place: without a usable primary account the pay is cash.
     */
    private Map<String, Payee> payees(Set<String> empNos) {
        Map<String, List<Object[]>> rows = new HashMap<>();
        for (Object[] b : repository.bankAccounts(empNos)) {
            rows.computeIfAbsent(str(b[0]), k -> new ArrayList<>()).add(b);
        }
        Map<String, Payee> payees = new HashMap<>();
        rows.forEach((empNo, accounts) -> payees.put(empNo, payee(accounts)));
        return payees;
    }

    private static Payee payee(List<Object[]> accounts) {
        List<Object[]> primary = accounts.stream().filter(b -> Boolean.TRUE.equals(b[4])).toList();
        for (Object[] b : primary) {
            if (cashReason(b) == null) {
                return new Payee(new Account(str(b[1]).trim(), str(b[2]).trim().toUpperCase(Locale.ENGLISH),
                        str(b[3])), null);
            }
        }
        if (!primary.isEmpty()) return new Payee(null, cashReason(primary.get(0)));
        boolean any = accounts.stream().anyMatch(b -> !blank(str(b[1])));
        return any ? new Payee(null, "No account is marked primary") : NO_ACCOUNT;
    }

    /** Null when the account can be paid into. */
    private static String cashReason(Object[] b) {
        if ("In-operative".equalsIgnoreCase(str(b[5]))) return "Primary account is in-operative";
        if (blank(str(b[1]))) return "No account number on the primary account";
        if (blank(str(b[2]))) return "No IFSC code on the primary account";
        return null;
    }

    private List<MasterCompanyBankAccount> companyAccounts(MasterCompany company) {
        if (company == null) return List.of();
        return companyBankRepository.findByCompanyCompanyIdAndIsActiveTrue(company.getCompanyId()).stream()
                .sorted(Comparator.comparing(MasterCompanyBankAccount::getBankAccountId))
                .toList();
    }

    /** The account asked for, else the first one marked for salary. It decides what counts as Transfer. */
    private static MasterCompanyBankAccount payingAccount(List<MasterCompanyBankAccount> accounts, Integer asked) {
        if (asked != null) {
            return accounts.stream().filter(a -> asked.equals(a.getBankAccountId())).findFirst()
                    .orElseThrow(() -> new ValidationException(
                            "That company bank account is not an active account of the company"));
        }
        return accounts.stream()
                .filter(a -> str(a.getAccountPurpose()).toLowerCase(Locale.ENGLISH).contains("salary"))
                .filter(a -> !blank(a.getIfscCode()))
                .findFirst()
                .orElse(null);
    }

    private static PaidRow paidRow(Object[] r) {
        return PaidRow.builder()
                .empNo(str(r[0])).empName(str(r[1])).paymentMode(str(r[2])).amount(dec(r[3]))
                .paidDate((LocalDate) r[4]).status(str(r[5])).accountNumber(str(r[6])).ifscCode(str(r[7]))
                .bankName(str(r[8])).companyBankName(str(r[9])).companyAccountNumber(str(r[10]))
                .companyIfscCode(str(r[11]))
                .build();
    }

    private static boolean recorded(PaidRow record) {
        return !record.getPaymentMode().isEmpty() && "PAID".equals(record.getStatus());
    }

    private static Payee recordedPayee(PaidRow record) {
        return "CASH".equals(record.getPaymentMode())
                ? new Payee(null, "Recorded as paid in cash")
                : new Payee(new Account(record.getAccountNumber(), record.getIfscCode(), record.getBankName()), null);
    }

    private List<RunOption> runs(String payMonth) {
        return repository.activeRuns(payMonth).stream()
                .map(r -> RunOption.builder()
                        .runId(((Number) r[0]).longValue()).runType(str(r[1])).status(str(r[2]))
                        .attemptNo(r[3] == null ? null : ((Number) r[3]).intValue()).remarks(str(r[4]))
                        .build())
                .toList();
    }

    // ── rows and totals ──────────────────────────────────────────────────────────────────────────

    private static BankSheet sheet(List<BankRow> rows) {
        List<BankRow> numbered = new ArrayList<>(rows.size());
        long total = 0;
        for (BankRow r : rows) {
            numbered.add(r.toBuilder().serialNo(numbered.size() + 1).build());
            total += r.getPayment();
        }
        return BankSheet.builder().rows(numbered).total(total).build();
    }

    private static CashSheet cashSheet(List<CashRow> rows) {
        List<CashRow> numbered = new ArrayList<>(rows.size());
        long total = 0;
        for (CashRow r : rows) {
            numbered.add(r.toBuilder().serialNo(numbered.size() + 1).build());
            total += r.getAmount();
        }
        return CashSheet.builder().rows(numbered).total(total).build();
    }

    /**
     * EPFO recomputes every contribution from the whole-rupee wages in the file (EE 12%, EPS 8.33%, and
     * employer EPF = 12% minus EPS), but payroll computes them on the unrounded base, so a row can be a
     * rupee out (wages 8746 with EE 1049 where 12% is 1050). Bring the three into line with the printed
     * wages. Only a difference of one rupee is treated as rounding; anything larger is a different rate
     * (another tier, a split month) and is left as payroll calculated it. Returns {ee, eps, epf}.
     */
    static long[] wholeRupeeShares(long wages, long ee, long eps, long epf, BigDecimal epsPct) {
        long due12 = percent(wages, new BigDecimal("12"), RoundingMode.HALF_UP);
        if (Math.abs(ee - due12) <= 1) ee = due12;
        if (Math.abs(eps + epf - due12) <= 1) {
            if (eps > 0 && epsPct != null) {
                eps = Math.min(percent(wages, epsPct, RoundingMode.HALF_UP), due12);
            }
            epf = due12 - eps;
        }
        return new long[]{ee, eps, epf};
    }

    /** {@code ncpDays} is the payslip's own LOP: days before the joining date are never non-contributing. */
    private static PfRow pfRow(Person p, String uan, long wages, long ee, long eps, long epf, long ncpDays) {
        // '#' and '~' form the field separator, so they cannot be allowed inside a name.
        String name = p.name.replaceAll("[#~\\r\\n]", " ").trim();
        long gross = rupees(p.gross);
        long epsWages = eps == 0 ? 0 : wages;
        long ncp = Math.max(0, ncpDays);
        String line = String.join(ECR_SEPARATOR, uan, name, Long.toString(gross), Long.toString(wages),
                Long.toString(epsWages), Long.toString(wages), Long.toString(ee), Long.toString(eps),
                Long.toString(epf), Long.toString(ncp), "0");
        return PfRow.builder()
                .empNo(p.empNo).uan(uan).memberName(name).grossWages(gross).epfWages(wages)
                .epsWages(epsWages).edliWages(wages).employeeContribution(ee).epsContribution(eps)
                .epfDifference(epf).ncpDays(ncp).refund(0).ecrLine(line).draft(p.draft)
                .build();
    }

    private PfAbstract pfAbstract(BenefitNormsSnapshot norms, long wages, int persons, long ee,
                                  long eps, long epf) {
        long admin = 0, edli = 0, edliAdmin = 0;
        if (norms != null && wages > 0) {
            admin = Math.max(minimumCharge, percent(wages, norms.epfAdmin(), RoundingMode.HALF_UP));
            edli = Math.max(minimumCharge, percent(wages, norms.edli(), RoundingMode.HALF_UP));
            edliAdmin = percent(wages, norms.edliAdmin(), RoundingMode.HALF_UP);
        }
        return PfAbstract.builder()
                .pfGrossPay(wages).persons(persons).employeeContribution(ee).pensionContribution(eps)
                .employerContribution(epf).adminCharges(admin).edliCharges(edli).edliAdminCharges(edliAdmin)
                .total(ee + eps + epf + admin + edli + edliAdmin)
                .build();
    }

    /** Employer ESI is worked out on the establishment total and rounded up once, as the challan is. */
    private static EsiAbstract esiAbstract(BenefitNormsSnapshot norms, long wages, int persons, long ee) {
        long er = norms == null ? 0 : percent(wages, norms.employerContribution(), RoundingMode.CEILING);
        return EsiAbstract.builder()
                .esiGrossPay(wages).persons(persons).employeeContribution(ee).employerContribution(er)
                .total(ee + er)
                .build();
    }

    // ── helpers ──────────────────────────────────────────────────────────────────────────────────

    private static long percent(long amount, BigDecimal pct, RoundingMode mode) {
        if (pct == null) return 0;
        return BigDecimal.valueOf(amount).multiply(pct).divide(HUNDRED, 0, mode).longValueExact();
    }

    /** Numeric order for employee, UAN and ESI numbers; plain text order for anything else. */
    static int compareCodes(String a, String b) {
        boolean na = a.matches("\\d+"), nb = b.matches("\\d+");
        if (na && nb) return new BigInteger(a).compareTo(new BigInteger(b));
        if (na != nb) return na ? -1 : 1;
        return a.compareToIgnoreCase(b);
    }

    private static Issue issue(String type, Person p, BigDecimal amount, String message) {
        return Issue.builder().type(type).empNo(p.empNo).empName(p.name).amount(amount).message(message).build();
    }

    private static YearMonth parseMonth(String payMonth) {
        try {
            return YearMonth.parse(payMonth);
        } catch (Exception e) {
            throw new ValidationException("payMonth must be in yyyy-MM format, e.g. 2026-11");
        }
    }

    private static String prefix(String ifsc) {
        String s = ifsc == null ? "" : ifsc.trim().toUpperCase(Locale.ENGLISH);
        return s.length() > 4 ? s.substring(0, 4) : s;
    }

    private static long rupees(BigDecimal v) { return v.setScale(0, RoundingMode.HALF_UP).longValueExact(); }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    private static String str(Object o) { return o == null ? "" : String.valueOf(o); }

    private static BigDecimal dec(Object o) {
        return o == null ? BigDecimal.ZERO
                         : (o instanceof BigDecimal b ? b : new BigDecimal(o.toString()));
    }
}
