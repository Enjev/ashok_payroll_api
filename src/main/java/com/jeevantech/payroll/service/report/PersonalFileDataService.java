package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.entity.employee.EmpBenefitDetail;
import com.jeevantech.payroll.entity.employee.EmpContactDetail;
import com.jeevantech.payroll.entity.employee.EmpEducationDetail;
import com.jeevantech.payroll.entity.employee.EmpFamilyDetail;
import com.jeevantech.payroll.entity.employee.EmpFitnessDetail;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpKycDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.BenefitsNorms;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterGeoTree;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.BenefitsNormsRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.service.storage.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Assembles a {@link PersonalFileReportData} from live employee records. Read-only and
 * transactional so EmpMaster's lazy collections (family, contact, education, job, fitness,
 * kyc) resolve without extra fetch-join queries, the same pattern
 * EmployeeService.mapToViewResponse relies on.
 *
 * <p>Every getter here is null-tolerant on purpose: the form pack is a printable artifact,
 * and a field the system doesn't hold becomes a ruled blank for hand entry rather than a
 * failed generation.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PersonalFileDataService {

    /** Used only when the employee's branch doesn't resolve to a company row. */
    private static final String FALLBACK_COMPANY_NAME = "ASHOK TEXTILE MILLS (P) LTD";

    /** Photos are ID-card portraits; anything past this is a mis-upload, and base64
     *  inflates by ~33% into the HTML we post to Gotenberg. */
    private static final long MAX_PHOTO_BYTES = 4L * 1024 * 1024;

    /** Scans of statutory cards; generous enough for a multi-page PDF, bounded so one
     *  bad upload can't blow up the render payload. */
    private static final long MAX_ATTACHMENT_BYTES = 12L * 1024 * 1024;

    /** Variable-type discriminator on master_variable: 2 = Deduction, so excluded from
     *  the "other allowances" column of the wages ledger. */
    private static final int VARIABLE_TYPE_DEDUCTION = 2;

    private final EmpMasterRepository empMasterRepository;
    private final com.jeevantech.payroll.repository.employee.EmpBenefitDetailRepository benefitDetailRepository;
    private final com.jeevantech.payroll.repository.employee.EmpFitnessDetailRepository fitnessDetailRepository;
    private final EmpSalaryAssignmentRepository salaryAssignmentRepository;
    private final MasterBranchRepository masterBranchRepository;
    private final BenefitsNormsRepository benefitsNormsRepository;
    private final FileStorageService fileStorageService;

    /**
     * No schema field exists for the ISO certification line printed on the ID card, so
     * it comes from configuration rather than a migration — overridable per environment.
     */
    @Value("${app.report.company-iso-line:An ISO 9001:2015 Certified Company}")
    private String companyIsoLine;

    @Transactional(readOnly = true)
    public PersonalFileReportData assemble(String empNo) {
        EmpMaster employee = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found: " + empNo));

        EmpBenefitDetail benefitRow = benefitDetailRepository.findByEmployee_EmpNo(empNo).orElse(null);
        EmpFitnessDetail fitnessRow = fitnessDetailRepository.findByEmployee_EmpNo(empNo).orElse(null);

        PersonalFileReportData.Attachments attachments = attachments(employee, benefitRow);
        List<PersonalFileReportData.WageRow> wageRows = wageRows(empNo);

        return new PersonalFileReportData(
                company(employee),
                employee(employee),
                job(employee, wageRows),
                benefit(benefitRow),
                fitness(fitnessRow),
                education(employee),
                address(employee),
                contact(employee),
                nominee(employee),
                wageRows,
                attachments,
                checklist(attachments)
        );
    }

    // ─────────────────────────── company ───────────────────────────

    /**
     * Company details come via the employee's branch. master_company has no address
     * column, so the head-office branch address stands in as the establishment address
     * printed on Form F and EPF Form 2.
     */
    private PersonalFileReportData.Company company(EmpMaster employee) {
        MasterBranch branch = null;
        EmpJobDetail job = employee.getJobDetail();
        if (job != null && job.getBranch() != null) {
            branch = masterBranchRepository.findByIdWithCompany(job.getBranch().getBranchId())
                    .orElse(job.getBranch());
        }

        String name = FALLBACK_COMPANY_NAME;
        String address = null;
        String phone = null;
        String place = null;
        String signatoryName = null;
        String signatoryDesignation = null;

        if (branch != null) {
            signatoryName = branch.getSignatoryName();
            signatoryDesignation = branch.getSignatoryDesignation();
            phone = branch.getPhone();
            address = branch.getAddress();
            place = placeName(branch.getGeoLocation());

            if (branch.getCompany() != null) {
                if (branch.getCompany().getCompanyName() != null) {
                    name = branch.getCompany().getCompanyName();
                }
                if (branch.getCompany().getPhone() != null) {
                    phone = branch.getCompany().getPhone();
                }
                // Head office address is the registered establishment address; prefer it
                // over the employee's own branch when they differ.
                Optional<MasterBranch> headOffice =
                        masterBranchRepository.findHeadOfficeByCompanyId(branch.getCompany().getCompanyId());
                if (headOffice.isPresent()) {
                    address = headOffice.get().getAddress();
                    if (placeName(headOffice.get().getGeoLocation()) != null) {
                        place = placeName(headOffice.get().getGeoLocation());
                    }
                }
            }
        }

        return new PersonalFileReportData.Company(
                name, address, phone, companyIsoLine, place, signatoryName, signatoryDesignation);
    }

    // ─────────────────────────── employee ───────────────────────────

    private PersonalFileReportData.Employee employee(EmpMaster employee) {
        return new PersonalFileReportData.Employee(
                employee.getEmpNo(),
                employee.getEmpName(),
                firstNameFor(employee),
                fatherOrHusbandName(employee),
                employee.getDob(),
                employee.getGender(),
                employee.getMaritalStatus(),
                lookup(employee.getReligionLookup()),
                lookup(employee.getNationality()),
                lookup(employee.getMotherTongue()),
                photoDataUri(employee.getPhoto())
        );
    }

    /**
     * Relation lookup values that mean "the employee's spouse". The RELATION lookup is
     * free-form master data and does not actually contain "Spouse" — the live rows are
     * "FATHER" and "Husband" — so matching on "Spouse" alone found nothing and item (2)
     * of the application form printed blank for every married employee who had their
     * husband on record. Matched case-insensitively, which also covers the lookup's
     * inconsistent casing.
     */
    private static final List<String> SPOUSE_RELATIONS = List.of("Spouse", "Husband", "Wife");
    private static final List<String> FATHER_RELATIONS = List.of("Father");

    /**
     * "Father's / Husband's Name" is one printed field on the reference form, and which
     * relation fills it depends on marital status: the hand-filled originals use the
     * husband's name for a married employee and the father's otherwise.
     */
    private String fatherOrHusbandName(EmpMaster employee) {
        List<EmpFamilyDetail> family = employee.getFamilyDetails();
        if (family == null || family.isEmpty()) {
            return null;
        }
        boolean married = employee.getMaritalStatus() != null
                && employee.getMaritalStatus().trim().equalsIgnoreCase("Married");
        if (married) {
            return relationNamed(family, SPOUSE_RELATIONS)
                    .or(() -> relationNamed(family, FATHER_RELATIONS))
                    .orElse(null);
        }
        return relationNamed(family, FATHER_RELATIONS)
                .or(() -> relationNamed(family, SPOUSE_RELATIONS))
                .orElse(null);
    }

    private Optional<String> relationNamed(List<EmpFamilyDetail> family, List<String> relations) {
        return family.stream()
                .filter(f -> f.getRelationType() != null
                        && relations.stream()
                                .anyMatch(r -> r.equalsIgnoreCase(f.getRelationType().getLookupValue())))
                .map(EmpFamilyDetail::getRelationName)
                .filter(n -> n != null && !n.isBlank())
                .findFirst();
    }

    // ─────────────────────────── job ───────────────────────────

    private PersonalFileReportData.Job job(EmpMaster employee, List<PersonalFileReportData.WageRow> wageRows) {
        EmpJobDetail job = employee.getJobDetail();
        if (job == null) {
            return new PersonalFileReportData.Job(null, null, null, null, null, null, null, null, null);
        }
        return new PersonalFileReportData.Job(
                job.getDateOfJoining(),
                lookup(job.getDivision()),
                lookup(job.getDepartment()),
                lookup(job.getDesignation()),
                job.getBranch() != null ? job.getBranch().getBranchName() : null,
                job.getSalaryCategory() != null ? job.getSalaryCategory().getCategoryName() : null,
                job.getWeekOffDay(),
                lookup(job.getAccommodation()),
                currentWage(job, wageRows)
        );
    }

    /**
     * The wage printed on the appointment letter and the office-use page.
     *
     * <p>Read from the salary assignment history in preference to
     * {@code emp_job_detail.basic_salary}, which despite its name does not hold the wage:
     * approving an assignment copies only the Basic <em>component</em> into it (and the
     * gross into {@code ctc}). Trusting it printed "Wages: 182" on the office-use page of
     * an employee the wage ledger overleaf showed on 520 — the same pack stating two
     * different wages. It is still the fallback for an employee with no assignment at
     * all, so the letter does not print "ஊதியம் ரூ." with no amount after it.
     */
    private BigDecimal currentWage(EmpJobDetail job, List<PersonalFileReportData.WageRow> wageRows) {
        // The row in force today, not simply the newest one: a future-dated revision is
        // already recorded before it takes effect, and printing it on an appointment
        // letter would state a wage the employee is not yet being paid. wageRows is
        // oldest-first, so the last row at or before today is the operative one.
        if (wageRows != null && !wageRows.isEmpty()) {
            LocalDate today = LocalDate.now();
            BigDecimal inForce = wageRows.stream()
                    .filter(r -> r.effectiveDate() == null || !r.effectiveDate().isAfter(today))
                    .reduce((earlier, later) -> later)
                    .map(PersonalFileReportData.WageRow::total)
                    .orElse(null);
            if (inForce != null && inForce.signum() > 0) {
                return inForce;
            }
        }
        if (job.getBasicSalary() != null && job.getBasicSalary().signum() > 0) {
            return job.getBasicSalary();
        }
        return null;
    }

    // ─────────────────────────── benefit / fitness / education ───────────────────────────

    private PersonalFileReportData.Benefit benefit(EmpBenefitDetail b) {
        if (b == null) {
            return new PersonalFileReportData.Benefit(false, null, null, false, null, null, null);
        }
        return new PersonalFileReportData.Benefit(
                Boolean.TRUE.equals(b.getIsPf()),
                b.getPfNo(),
                b.getUanNo(),
                Boolean.TRUE.equals(b.getIsEsi()),
                b.getEsiNo(),
                b.getUhIdNo(),
                b.getVolPfPct()
        );
    }

    private PersonalFileReportData.Fitness fitness(EmpFitnessDetail f) {
        if (f == null) {
            return new PersonalFileReportData.Fitness(null, null, null, null, null, false, null);
        }
        return new PersonalFileReportData.Fitness(
                lookup(f.getBloodGroup()),
                f.getHeight(),
                f.getWeight(),
                f.getIdMark1(),
                f.getIdMark2(),
                f.getHandicapCategory() != null,
                lookup(f.getHandicapCategory())
        );
    }

    /** The form prints one qualification — the most recently completed one. */
    private PersonalFileReportData.Education education(EmpMaster employee) {
        List<EmpEducationDetail> education = employee.getEducationDetails();
        if (education == null || education.isEmpty()) {
            return new PersonalFileReportData.Education(null, null, null, null, null, null);
        }
        EmpEducationDetail latest = education.stream()
                .max(Comparator.comparing(EmpEducationDetail::getYearPass,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .orElse(null);
        if (latest == null) {
            return new PersonalFileReportData.Education(null, null, null, null, null, null);
        }
        return new PersonalFileReportData.Education(
                lookup(latest.getQualification()),
                latest.getInstitute() != null ? latest.getInstitute().getNodeName() : null,
                latest.getUniversityBoard() != null ? latest.getUniversityBoard().getNodeName() : null,
                lookup(latest.getCollegeDepartment()),
                latest.getScore(),
                latest.getYearPass()
        );
    }

    // ─────────────────────────── address / contact ───────────────────────────

    private PersonalFileReportData.Address address(EmpMaster employee) {
        EmpContactDetail current = contactByType(employee, "CURRENT");
        EmpContactDetail permanent = contactByType(employee, "PERMANENT");
        EmpContactDetail geoSource = permanent != null ? permanent : current;

        return new PersonalFileReportData.Address(
                current != null ? current.getAddressText() : null,
                permanent != null ? permanent.getAddressText()
                        : (current != null ? current.getAddressText() : null),
                geoSource != null && geoSource.getPincode() != null
                        ? String.valueOf(geoSource.getPincode()) : null,
                geoSource != null ? geoName(geoSource.getDistrictGeo()) : null,
                geoSource != null ? geoName(geoSource.getCurrentStateGeo()) : null,
                geoSource != null ? geoName(geoSource.getCountryGeo()) : null
        );
    }

    private PersonalFileReportData.Contact contact(EmpMaster employee) {
        List<EmpContactDetail> contacts = employee.getContactDetails();
        if (contacts == null || contacts.isEmpty()) {
            return new PersonalFileReportData.Contact(null, null, null);
        }
        EmpContactDetail current = contactByType(employee, "CURRENT");
        return new PersonalFileReportData.Contact(
                firstNonBlank(current != null ? current.getMobileNo() : null,
                        contacts.stream().map(EmpContactDetail::getMobileNo)),
                firstNonBlank(current != null ? current.getResMobileNo() : null,
                        contacts.stream().map(EmpContactDetail::getResMobileNo)),
                firstNonBlank(current != null ? current.getEmailId() : null,
                        contacts.stream().map(EmpContactDetail::getEmailId))
        );
    }

    private EmpContactDetail contactByType(EmpMaster employee, String addressType) {
        EmpContactDetail contact = employee.getContactByType(addressType);
        return contact != null ? contact : employee.getPrimaryContact();
    }

    // ─────────────────────────── nominee ───────────────────────────

    /**
     * All three nomination forms (Form 34, Form F, EPF Form 2) print the family member
     * flagged as heir. Where several are flagged, the largest share wins; where none is,
     * the forms print blank nominee rows for hand entry.
     */
    private PersonalFileReportData.Nominee nominee(EmpMaster employee) {
        List<EmpFamilyDetail> family = employee.getFamilyDetails();
        if (family == null || family.isEmpty()) {
            return null;
        }
        Optional<EmpFamilyDetail> heir = family.stream()
                .filter(f -> Boolean.TRUE.equals(f.getHeirshipStatus()))
                .max(Comparator.comparing(EmpFamilyDetail::getHeirshipPct,
                        Comparator.nullsFirst(Comparator.naturalOrder())));
        if (heir.isEmpty()) {
            return null;
        }

        EmpFamilyDetail f = heir.get();
        // Nominee address isn't captured on the family record — the statutory forms
        // fall back to the employee's permanent address, which is what the hand-filled
        // originals do too.
        PersonalFileReportData.Address address = address(employee);
        return new PersonalFileReportData.Nominee(
                f.getRelationName(),
                lookup(f.getRelationType()),
                f.getDob(),
                ageFrom(f.getDob()),
                address.permanent(),
                f.getHeirshipPct()
        );
    }

    private Integer ageFrom(LocalDate dob) {
        return dob == null ? null : Period.between(dob, LocalDate.now()).getYears();
    }

    // ─────────────────────────── wages history ───────────────────────────

    /**
     * The wages ledger, newest last so it reads as a running history. There is no DA or
     * total column in the schema: each assignment carries variable lines, so DA is the
     * line named "DA" and "other allowances" is every remaining non-deduction line.
     * PF/ESI percentages are the global statutory rates — master_benefits_norms holds one
     * row per scheme, not one per employee.
     */
    private List<PersonalFileReportData.WageRow> wageRows(String empNo) {
        List<EmpSalaryAssignment> assignments =
                salaryAssignmentRepository.findWageHistoryForReport(empNo);
        if (assignments == null || assignments.isEmpty()) {
            return List.of();
        }

        BigDecimal pfPct = employeeContribution("PF");
        BigDecimal esiPct = employeeContribution("ESI");

        List<PersonalFileReportData.WageRow> rows = new ArrayList<>();
        for (EmpSalaryAssignment a : assignments) {
            // basic_salary on the assignment is the GROSS the category's percentages are
            // split from, not the Basic component: for a Worker on 450/day it holds 450,
            // and the variables hold Basic 157.50, DA 135, HRA 112.50, WA 22.50, SI 22.50
            // — which add back up to 450. Taking basic_salary as the Basic column and then
            // adding the variables on top counted every rupee twice and printed a Total of
            // 900 on a signed statutory sheet. The columns come from the variables alone.
            BigDecimal basic = BigDecimal.ZERO;
            BigDecimal da = BigDecimal.ZERO;
            BigDecimal other = BigDecimal.ZERO;
            boolean sawEarning = false;

            if (a.getVariables() != null) {
                for (SalaryAssignmentVariable v : a.getVariables()) {
                    if (isDeduction(v)) {
                        continue;
                    }
                    sawEarning = true;
                    BigDecimal amount = orZero(v.getCalculatedAmount());
                    if (isBasicComponent(v.getVariableName())) {
                        basic = basic.add(amount);
                    } else if (isDearnessAllowance(v.getVariableName())) {
                        da = da.add(amount);
                    } else {
                        other = other.add(amount);
                    }
                }
            }

            // No component breakdown recorded (a category configured with no variables, or
            // a row written before variables were captured): the gross is all that is known,
            // and printing it as Basic beats printing an empty ledger line.
            if (!sawEarning) {
                basic = orZero(a.getBasicSalary());
            }

            rows.add(new PersonalFileReportData.WageRow(
                    a.getEffectiveDate(), basic, da, other, basic.add(da).add(other), pfPct, esiPct));
        }

        rows.sort(Comparator.comparing(PersonalFileReportData.WageRow::effectiveDate,
                Comparator.nullsFirst(Comparator.naturalOrder())));
        return rows;
    }

    private boolean isDeduction(SalaryAssignmentVariable v) {
        return v.getVariable() != null
                && v.getVariable().getType() != null
                && v.getVariable().getType() == VARIABLE_TYPE_DEDUCTION;
    }

    /**
     * Whether a salary variable is the Basic component. Matched by name because the
     * category's variables carry no role flag — a variable is just a name and a
     * percentage — and the statutory wage sheet has a dedicated Basic column that must
     * not be lumped in with allowances.
     */
    private boolean isBasicComponent(String variableName) {
        if (variableName == null) {
            return false;
        }
        String normalised = variableName.trim().toLowerCase();
        return normalised.equals("basic") || normalised.startsWith("basic ")
                || normalised.equals("basic salary") || normalised.equals("basic pay");
    }

    private boolean isDearnessAllowance(String variableName) {
        if (variableName == null) {
            return false;
        }
        String normalised = variableName.trim().toLowerCase();
        return normalised.equals("da") || normalised.contains("dearness");
    }

    private BigDecimal employeeContribution(String benefitName) {
        return benefitsNormsRepository.findEffectiveFor(benefitName, java.time.LocalDate.now()).stream().findFirst()
                .map(BenefitsNorms::getEmployeeContribution)
                .orElse(null);
    }

    // ─────────────────────────── attachments ───────────────────────────

    /**
     * Pulls the scanned supporting documents. Each is fetched eagerly here (rather than
     * linked) because Gotenberg can't reach our storage: images get inlined as data URIs
     * and PDFs get merged onto the rendered pack afterwards. A document that's absent or
     * unreadable becomes null, which the pack renders as a "not attached" placeholder page.
     */
    private PersonalFileReportData.Attachments attachments(EmpMaster employee, EmpBenefitDetail benefit) {
        EmpKycDetail ageProof = ageProofKyc(employee);

        return new PersonalFileReportData.Attachments(
                ageProof != null ? load(ageProof.getAttachment(), ageProofLabel(ageProof, "front")) : null,
                ageProof != null ? load(ageProof.getAttachmentBack(), ageProofLabel(ageProof, "back")) : null,
                benefit != null ? load(benefit.getEpfForm2Doc(), "EPF Form 2 (Revised)") : null,
                benefit != null ? load(benefit.getEsicPehchanDoc(), "ESIC e-Pehchan Card") : null
        );
    }

    /**
     * The checklist's "Age Proof Certificate" is satisfied by the identity document
     * carrying the date of birth — Aadhaar in practice. Prefers an Aadhaar record,
     * otherwise falls back to whichever KYC record actually has a scan attached.
     */
    private EmpKycDetail ageProofKyc(EmpMaster employee) {
        List<EmpKycDetail> kyc = employee.getKycDetails();
        if (kyc == null || kyc.isEmpty()) {
            return null;
        }
        return kyc.stream()
                .filter(k -> k.getKycType() != null
                        && k.getKycType().getLookupValue() != null
                        && k.getKycType().getLookupValue().toLowerCase().contains("aadh"))
                .filter(k -> k.getAttachment() != null)
                .findFirst()
                .or(() -> kyc.stream().filter(k -> k.getAttachment() != null).findFirst())
                .orElse(null);
    }

    private String ageProofLabel(EmpKycDetail kyc, String side) {
        String type = lookup(kyc.getKycType());
        String base = type != null ? type : "Age Proof";
        return "back".equals(side) ? base + " (reverse)" : base;
    }

    private PersonalFileReportData.Attachment load(String storedValue, String label) {
        byte[] bytes = fileStorageService.downloadBytes(storedValue, MAX_ATTACHMENT_BYTES);
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        String contentType = fileStorageService.probeContentType(storedValue);
        if (contentType == null) {
            contentType = guessContentType(storedValue);
        }
        String dataUri = contentType.startsWith("image/")
                ? "data:" + contentType + ";base64," + Base64.getEncoder().encodeToString(bytes)
                : null;

        int pageCount = contentType.contains("pdf") ? countPdfPages(bytes) : 0;
        boolean oversized = pageCount > MAX_ATTACHMENT_PAGES;
        if (oversized) {
            log.warn("Attachment '{}' is {} pages (limit {}) — not merging it into the pack; "
                            + "the uploaded file is probably wrong", label, pageCount, MAX_ATTACHMENT_PAGES);
        }
        return new PersonalFileReportData.Attachment(
                label, contentType, bytes, dataUri, pageCount, oversized);
    }

    // ─────────────────────────── checklist ───────────────────────────

    /**
     * The cover checklist. Generated documents are always available; the rows backed by
     * a scanned upload reflect whether the file is actually on file, so the printed tick
     * carries real information instead of being left for HR to mark by hand.
     */
    private List<PersonalFileReportData.ChecklistRow> checklist(PersonalFileReportData.Attachments a) {
        boolean hasAgeProof = a.ageProofFront() != null || a.ageProofBack() != null;
        List<PersonalFileReportData.ChecklistRow> rows = new ArrayList<>();
        rows.add(row(1, "APPLICATION FORM", true));
        rows.add(row(2, "AGE PROOF CERTIFICATE", hasAgeProof));
        rows.add(row(3, "APPOINTMENT ORDER", true));
        rows.add(row(4, "WAGES HISTORY", true));
        rows.add(row(5, "TERMS & CONDITIONS", true));
        rows.add(row(6, "EMPLOYEE'S DECLARATION", true));
        rows.add(row(7, "NON DISCLOSURE FORM", true));
        rows.add(row(8, "INDUCTION TRAINING DETAILS", true));
        rows.add(row(9, "INDUCTION TRAINING PROGRAM / CT-PAT", true));
        rows.add(row(10, "SUPPLY CHAIN SECURITY / TRAINING & AWARENESS", true));
        rows.add(row(11, "NOMINATION FORM – NO.34", true));
        rows.add(row(12, "FORM –F", true));
        rows.add(row(13, "PF DECLARATION FORM", true));
        rows.add(row(14, "ESI DECLARATION FORM", a.esicPehchan() != null));
        rows.add(row(15, "BACKGROUND & ADDRESS VERIFICATION", true));
        rows.add(row(16, "ID CARD XEROX COPY", true));
        return rows;
    }

    private PersonalFileReportData.ChecklistRow row(int serial, String label, boolean available) {
        return new PersonalFileReportData.ChecklistRow(serial, label, available);
    }

    /**
     * A statutory scan is one or two pages. Anything longer is almost certainly the wrong
     * file, and merging it silently multiplies the length of the pack — which is exactly
     * what happened when a copy of the 20-page design prototype was uploaded as an
     * employee's EPF form. Past this, the document is reported rather than appended.
     */
    private static final int MAX_ATTACHMENT_PAGES = 10;

    /**
     * Page count of a PDF, by counting page objects in the raw bytes.
     *
     * <p>Deliberately a heuristic and not a PDF parse: this only needs to catch
     * "implausibly long", and pulling in a PDF library to count pages would be a poor
     * trade. Returns 0 when the count can't be established — page objects inside
     * compressed object streams (PDF 1.5+) aren't visible as plain text — and callers
     * treat 0 as "unknown, allow it" so a valid document is never rejected by a
     * limitation of this check.
     */
    private int countPdfPages(byte[] pdf) {
        if (pdf == null || pdf.length == 0) {
            return 0;
        }
        // ISO-8859-1 maps every byte to a char 1:1, so binary content survives the
        // round-trip without the replacement characters UTF-8 would introduce.
        String raw = new String(pdf, java.nio.charset.StandardCharsets.ISO_8859_1);
        java.util.regex.Matcher m = PAGE_OBJECT.matcher(raw);
        int count = 0;
        while (m.find()) {
            count++;
        }
        return count;
    }

    /** {@code /Type /Page} but not {@code /Type /Pages} (the tree node, not a leaf). */
    private static final java.util.regex.Pattern PAGE_OBJECT =
            java.util.regex.Pattern.compile("/Type\\s*/Page(?![s/A-Za-z])");

    /**
     * First name for the generated file name. Prefers the dedicated column, falling back
     * to the first token of the full name — {@code first_name} is nullable and is empty on
     * a fair number of rows.
     */
    private String firstNameFor(EmpMaster employee) {
        if (employee.getFirstName() != null && !employee.getFirstName().isBlank()) {
            return employee.getFirstName().trim();
        }
        String full = employee.getEmpName();
        if (full == null || full.isBlank()) {
            return null;
        }
        return full.trim().split("\\s+")[0];
    }

    // ─────────────────────────── shared helpers ───────────────────────────

    private String lookup(MasterCommonLookup value) {
        return value != null ? value.getLookupValue() : null;
    }

    private String geoName(MasterGeoTree geo) {
        return geo != null ? geo.getNodeName() : null;
    }

    /**
     * The "Place:" line on Form F and EPF Form 2 wants a town, but a branch's geo node may
     * sit at any level of the geo tree — ours points at the country, which printed
     * "Place: India". A wrong place on a statutory form is worse than a blank one, so
     * anything that isn't a town-level node is treated as unknown and left as a ruled blank.
     */
    private String placeName(MasterGeoTree geo) {
        if (geo == null || geo.getNodeName() == null) {
            return null;
        }
        String type = geo.getNodeType();
        if (type == null) {
            return null;
        }
        String normalised = type.trim().toUpperCase();
        if ("COUNTRY".equals(normalised) || "STATE".equals(normalised)) {
            return null;
        }
        return geo.getNodeName();
    }

    private BigDecimal orZero(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    private String firstNonBlank(String preferred, java.util.stream.Stream<String> fallbacks) {
        if (preferred != null && !preferred.isBlank()) {
            return preferred;
        }
        return fallbacks.filter(v -> v != null && !v.isBlank()).findFirst().orElse(null);
    }

    /**
     * Inlines the photo as a data URI. Every other read path in the app hands the client
     * a presigned URL, but that's useless here: Gotenberg fetches nothing — it only sees
     * the HTML we post it plus the font parts — so a linked image renders as a broken
     * glyph. Returns null (→ placeholder box) whenever the photo is absent, oversized,
     * or unreadable; a missing photo must never fail the report.
     */
    private String photoDataUri(String storedValue) {
        byte[] bytes = fileStorageService.downloadBytes(storedValue, MAX_PHOTO_BYTES);
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        String contentType = fileStorageService.probeContentType(storedValue);
        if (contentType == null || !contentType.startsWith("image/")) {
            contentType = guessImageContentType(storedValue);
        }
        return "data:" + contentType + ";base64," + Base64.getEncoder().encodeToString(bytes);
    }

    private String guessImageContentType(String storedValue) {
        String lower = storedValue == null ? "" : storedValue.toLowerCase();
        return lower.contains(".png") ? "image/png" : "image/jpeg";
    }

    private String guessContentType(String storedValue) {
        String lower = storedValue == null ? "" : storedValue.toLowerCase();
        if (lower.contains(".pdf")) {
            return "application/pdf";
        }
        return guessImageContentType(storedValue);
    }
}
