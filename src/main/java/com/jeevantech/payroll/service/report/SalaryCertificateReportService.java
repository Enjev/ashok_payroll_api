package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.SalaryCertificateData;
import com.jeevantech.payroll.entity.employee.*;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable;
import com.jeevantech.payroll.exception.EmployeeNotFoundException;
import com.jeevantech.payroll.repository.employee.*;
import com.jeevantech.payroll.service.salary.engine.BenefitNormsResolver;
import com.jeevantech.payroll.service.salary.engine.BenefitNormsSnapshot;
import com.jeevantech.payroll.service.salary.engine.StatutoryCalculator;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SalaryCertificateReportService {

    private static final String TEMPLATE = "reports/salary-certificate";
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final BigDecimal DAYS_26 = new BigDecimal("26");

    /** Protective disclaimer shown on the certificate (kept in sync with the HTML template). */
    // ── Fallback table column positions (PDF points from the left edge) ───────────────
    // Header, data rows, totals and the Paid line all read from these, so the five columns
    // cannot drift apart from one another the way they did when each row re-derived its own
    // offsets.
    private static final float COL_PARTICULARS     = 55f;
    private static final float COL_SCALE           = 185f;
    private static final float COL_EARNINGS        = 250f;
    private static final float COL_DED_PARTICULARS = 335f;
    private static final float COL_DEDUCTION       = 460f;

    static final String DISCLAIMER_TITLE = "Important Note / Disclaimer";
    static final String DISCLAIMER_BODY =
            "This certificate is issued at the employee’s request based on company records as of the date of issue "
                    + "and is intended for salary/income verification only. It does not guarantee continued employment, "
                    + "future salary, benefits, or any other payment, nor does it create any financial liability or "
                    + "obligation for the company. Any third party relying on this certificate should independently "
                    + "verify the information with the company.";

    private final EmpMasterRepository empMasterRepository;
    private final EmpJobDetailRepository empJobDetailRepository;
    private final EmpContactDetailRepository empContactDetailRepository;
    private final EmpBenefitDetailRepository empBenefitDetailRepository;
    private final EmpSalaryAssignmentRepository empSalaryAssignmentRepository;
    private final MasterCompanyRepository masterCompanyRepository;
    private final BenefitNormsResolver benefitNormsResolver;
    private final MasterCommonLookupRepository lookupRepository;
    private final SpringTemplateEngine templateEngine;
    private final ReportRenderer reportRenderer;

    @Transactional(readOnly = true)
    public SalaryCertificateData buildSalaryCertificateData(String empNo) {
        EmpMaster emp = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));

        EmpJobDetail job = empJobDetailRepository.findByEmployee_EmpNo(empNo).orElse(null);
        EmpBenefitDetail benefit = empBenefitDetailRepository.findByEmployee_EmpNo(empNo).orElse(null);

        // 1. Current Date
        String certDate = LocalDate.now().format(DATE_FMT);

        // 2. Gender and Marital Status -> Prefix (Mrs. / Miss / Mr.)
        String gender = emp.getGender() != null ? emp.getGender().trim().toLowerCase() : "";
        String marital = emp.getMaritalStatus() != null ? emp.getMaritalStatus().trim().toLowerCase() : "";
        String prefix = "Mr.";
        if (gender.startsWith("f") || gender.contains("female") || gender.contains("women")) {
            if (marital.startsWith("m") || marital.contains("married")) {
                prefix = "Mrs.";
            } else {
                prefix = "Miss";
            }
        }

        // 3. Designation
        String designation = "Employee";
        if (job != null && job.getDesignation() != null && job.getDesignation().getLookupValue() != null) {
            designation = job.getDesignation().getLookupValue();
        }

        // 4. Company Name
        String companyName = "Ashok Textile Mills (P) Ltd";
        if (job != null && job.getBranch() != null && job.getBranch().getCompany() != null) {
            companyName = job.getBranch().getCompany().getCompanyName();
        } else {
            Optional<MasterCompany> compOpt = masterCompanyRepository.findByIsActiveTrue().stream().findFirst();
            if (compOpt.isPresent() && compOpt.get().getCompanyName() != null && !compOpt.get().getCompanyName().isBlank()) {
                companyName = compOpt.get().getCompanyName();
            }
        }

        // 5. Salary Assignment
        List<EmpSalaryAssignment> assignments = empSalaryAssignmentRepository.findByEmployee_EmpNoOrderByEffectiveDateDesc(empNo);
        EmpSalaryAssignment assignment = assignments.stream()
                .filter(a -> "ACTIVE".equalsIgnoreCase(a.getStatus()) && a.getEffectiveTo() == null)
                .findFirst()
                .or(() -> assignments.stream().findFirst())
                .orElse(null);

        // Determine if Worker vs Staff
        boolean isWorker = false;
        if (assignment != null && assignment.getSalaryCategory() != null) {
            String catName = assignment.getSalaryCategory().getCategoryName();
            Integer salaryType = assignment.getSalaryCategory().getSalaryType();
            if (catName != null && catName.toLowerCase().contains("worker")) {
                isWorker = true;
            } else if (salaryType != null && isDailySalaryType(salaryType)) {
                isWorker = true;
            }
        } else if (job != null && job.getSalaryCategory() != null) {
            String catName = job.getSalaryCategory().getCategoryName();
            if (catName != null && catName.toLowerCase().contains("worker")) {
                isWorker = true;
            }
        }

        DecimalFormat dfInt = new DecimalFormat("#,##0");
        DecimalFormat dfMoney = new DecimalFormat("#,##0.0");

        List<SalaryCertificateData.LineItem> earningsLines = new ArrayList<>();
        List<SalaryCertificateData.LineItem> variableDeductionLines = new ArrayList<>();

        BigDecimal totalScale = BigDecimal.ZERO;
        BigDecimal totalEarnings = BigDecimal.ZERO;
        BigDecimal pfBaseEarnings = BigDecimal.ZERO;
        BigDecimal esiBaseEarnings = BigDecimal.ZERO;
        BigDecimal variableDeductionsTotal = BigDecimal.ZERO;

        if (assignment != null && assignment.getVariables() != null && !assignment.getVariables().isEmpty()) {
            List<SalaryAssignmentVariable> sortedVars = new ArrayList<>(assignment.getVariables());
            sortedVars.sort(Comparator.comparingInt(this::getVariableSortOrder));

            for (SalaryAssignmentVariable v : sortedVars) {
                // Fetch dynamic particulars name from master_variable (fallback to assignment variable name)
                String varName = null;
                if (v.getVariable() != null && v.getVariable().getVariableName() != null && !v.getVariable().getVariableName().isBlank()) {
                    varName = v.getVariable().getVariableName().trim();
                } else if (v.getVariableName() != null && !v.getVariableName().isBlank()) {
                    varName = v.getVariableName().trim();
                } else {
                    varName = "Allowance";
                }

                BigDecimal scale = v.getCalculatedAmount() != null ? v.getCalculatedAmount() : BigDecimal.ZERO;
                boolean isDeduction = (v.getVariable() != null && Integer.valueOf(2).equals(v.getVariable().getType()))
                        || (v.getVariable() == null && (varName.toLowerCase().contains("deduction") || varName.toLowerCase().contains("fee") || varName.toLowerCase().contains("advance")));

                if (isDeduction) {
                    BigDecimal dedAmount = isWorker
                            ? scale.multiply(DAYS_26).setScale(1, RoundingMode.HALF_UP)
                            : scale.setScale(1, RoundingMode.HALF_UP);
                    variableDeductionLines.add(SalaryCertificateData.LineItem.builder()
                            .particulars(varName)
                            .scale("")
                            .amount(dfMoney.format(dedAmount))
                            .build());
                    variableDeductionsTotal = variableDeductionsTotal.add(dedAmount);
                } else {
                    // Earnings component with dynamic particular name from master_variable
                    BigDecimal lineEarnings = isWorker
                            ? scale.multiply(DAYS_26).setScale(1, RoundingMode.HALF_UP)
                            : scale.setScale(1, RoundingMode.HALF_UP);

                    earningsLines.add(SalaryCertificateData.LineItem.builder()
                            .particulars(varName)
                            .scale(formatScale(scale, isWorker))
                            .amount(dfMoney.format(lineEarnings))
                            .build());

                    totalScale = totalScale.add(scale);
                    totalEarnings = totalEarnings.add(lineEarnings);

                    // Variable-based statutory eligibility flags
                    boolean isPfVar = false;
                    boolean isEsiVar = false;
                    if (v.getVariable() != null) {
                        isPfVar = Boolean.TRUE.equals(v.getVariable().getPf());
                        isEsiVar = Boolean.TRUE.equals(v.getVariable().getEsi());
                    } else {
                        // Fallback when MasterVariable is unlinked (legacy data or mock tests)
                        String lower = varName.toLowerCase();
                        if (lower.contains("basic") || lower.equals("da") || lower.contains("dearness")) {
                            isPfVar = true;
                        }
                        if (lower.contains("basic") || lower.equals("da") || lower.contains("dearness")
                                || lower.contains("hra") || lower.contains("house rent") || lower.contains("si")) {
                            isEsiVar = true;
                        }
                    }

                    if (isPfVar) {
                        pfBaseEarnings = pfBaseEarnings.add(lineEarnings);
                    }
                    if (isEsiVar) {
                        esiBaseEarnings = esiBaseEarnings.add(lineEarnings);
                    }
                }
            }
        }

        // Fallback when no variables present
        if (earningsLines.isEmpty() && assignment != null && assignment.getBasicSalary() != null) {
            BigDecimal basicScale = assignment.getBasicSalary();
            BigDecimal basicEarnings = isWorker
                    ? basicScale.multiply(DAYS_26).setScale(1, RoundingMode.HALF_UP)
                    : basicScale.setScale(1, RoundingMode.HALF_UP);

            earningsLines.add(SalaryCertificateData.LineItem.builder()
                    .particulars("Basic")
                    .scale(formatScale(basicScale, isWorker))
                    .amount(dfMoney.format(basicEarnings))
                    .build());

            totalScale = basicScale;
            totalEarnings = basicEarnings;
            pfBaseEarnings = basicEarnings;
            esiBaseEarnings = basicEarnings;
        }

        String wageRateStatement;
        if (isWorker) {
            wageRateStatement = "getting wages Rs." + dfInt.format(totalScale) + "/- Per Day.";
        } else {
            totalScale = totalEarnings;
            wageRateStatement = "getting Salary Rs." + dfInt.format(totalEarnings) + "/- Per Month.";
        }

        // 6. ESI & PF Deductions (Variable-based calculation)
        boolean isEsiEligible = benefit != null && Boolean.TRUE.equals(benefit.getIsEsi());
        boolean isPfEligible = benefit != null && Boolean.TRUE.equals(benefit.getIsPf());

        // Rates, ceilings, minimum limits and rounding all come from Payroll Settings > Benefits Norms
        // (master_benefits_norms), resolved for the certificate date through the same engine classes
        // payroll uses, so the certificate can never disagree with the payslip.
        LocalDate asOf = LocalDate.now();
        BenefitNormsSnapshot esiNorms = isEsiEligible ? requireNorms(BenefitNormsResolver.ESI, asOf) : null;
        BenefitNormsSnapshot pfNorms = isPfEligible ? requireNorms(BenefitNormsResolver.PF, asOf) : null;

        BigDecimal esiAmount = BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
        if (isEsiEligible && esiBaseEarnings.signum() > 0) {
            // esiBaseEarnings is the full-month contracted ESI base, so it also drives the
            // above-ceiling exemption.
            esiAmount = StatutoryCalculator.esi(esiBaseEarnings, esiBaseEarnings, esiNorms, null, null, true)
                    .getEmployeeEsi().setScale(1, RoundingMode.HALF_UP);
        }

        BigDecimal pfAmount = BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
        if (isPfEligible && pfBaseEarnings.signum() > 0) {
            pfAmount = StatutoryCalculator.pf(pfBaseEarnings, pfNorms, null, null, true)
                    .getEmployeePf().setScale(1, RoundingMode.HALF_UP);
        }

        // Build deduction lines: statutory deductions (ESI, PF) followed by variable deductions
        List<SalaryCertificateData.LineItem> deductionLines = new ArrayList<>();
        deductionLines.add(SalaryCertificateData.LineItem.builder()
                .particulars("ESI")
                .scale("")
                .amount(dfMoney.format(esiAmount))
                .build());

        deductionLines.add(SalaryCertificateData.LineItem.builder()
                .particulars("PF")
                .scale("")
                .amount(dfMoney.format(pfAmount))
                .build());

        deductionLines.addAll(variableDeductionLines);

        BigDecimal totalDeductions = esiAmount.add(pfAmount).add(variableDeductionsTotal).setScale(1, RoundingMode.HALF_UP);
        BigDecimal netPaid = totalEarnings.subtract(totalDeductions).setScale(1, RoundingMode.HALF_UP);

        // Address lines from contact
        List<String> addressLines = new ArrayList<>();
        Optional<EmpContactDetail> contactOpt = empContactDetailRepository
                .findFirstByEmployee_EmpNoOrderByIsPrimaryDesc(empNo);
        if (contactOpt.isPresent()) {
            EmpContactDetail contact = contactOpt.get();
            if (contact.getAddressText() != null && !contact.getAddressText().isBlank()) {
                addressLines.add(contact.getAddressText().trim());
            }
            StringBuilder cityState = new StringBuilder();
            if (contact.getDistrictGeo() != null && contact.getDistrictGeo().getNodeName() != null) {
                cityState.append(contact.getDistrictGeo().getNodeName());
            }
            if (contact.getCurrentStateGeo() != null && contact.getCurrentStateGeo().getNodeName() != null) {
                if (cityState.length() > 0) cityState.append(", ");
                cityState.append(contact.getCurrentStateGeo().getNodeName());
            }
            if (contact.getPincode() != null) {
                if (cityState.length() > 0) cityState.append(" - ");
                cityState.append(contact.getPincode());
            }
            if (cityState.length() > 0) {
                addressLines.add(cityState.toString());
            }
        }

        return SalaryCertificateData.builder()
                .certificateDate(certDate)
                .employeePrefix(prefix)
                .employeeName(emp.getEmpName() != null ? emp.getEmpName().trim().toUpperCase() : "")
                .empNo(empNo)
                .designation(designation)
                .worker(isWorker)
                .wageRateStatement(wageRateStatement)
                .earningsLines(earningsLines)
                .deductionLines(deductionLines)
                .totalScale(formatScale(totalScale, isWorker))
                .totalEarnings(dfMoney.format(totalEarnings))
                .totalDeductions(dfMoney.format(totalDeductions))
                .netPaid(dfMoney.format(netPaid))
                .companyName(companyName)
                .signatoryName("")
                .signatoryTitle("Authorized Signatory")
                .recipientAddressLines(addressLines)
                .build();
    }

    private BenefitNormsSnapshot requireNorms(String benefitName, LocalDate asOf) {
        return benefitNormsResolver.resolve(benefitName, asOf).orElseThrow(() -> new IllegalStateException(
                "No active " + benefitName + " benefit norms effective on " + asOf
                        + ". Configure it in Payroll Settings > Benefits Norms."));
    }

    private int getVariableSortOrder(SalaryAssignmentVariable v) {
        if (v.getVariable() != null && v.getVariable().getId() != null) {
            return v.getVariable().getId();
        }
        String name = v.getVariableName() != null ? v.getVariableName().trim().toLowerCase() : "";
        if (name.contains("basic")) return 1;
        if (name.equals("da") || name.contains("dearness")) return 2;
        if (name.contains("hra") || name.contains("house")) return 3;
        if (name.contains("wa") || name.contains("wash")) return 4;
        return 100;
    }

    private String formatScale(BigDecimal scale, boolean isWorker) {
        if (scale == null) return "0";
        if (isWorker) {
            if (scale.stripTrailingZeros().scale() <= 0) {
                return String.valueOf(scale.longValue());
            }
            return new DecimalFormat("#,##0.0").format(scale);
        } else {
            if (scale.stripTrailingZeros().scale() <= 0) {
                return String.valueOf(scale.longValue());
            }
            return new DecimalFormat("#,##0.0").format(scale);
        }
    }

    private boolean isDailySalaryType(Integer lookupId) {
        try {
            Optional<MasterCommonLookup> lookup = lookupRepository.findById(lookupId);
            if (lookup.isPresent()) {
                String val = lookup.get().getLookupValue();
                return val != null && val.trim().equalsIgnoreCase("DAILY");
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    public byte[] generateSalaryCertificatePdf(String empNo) {
        SalaryCertificateData data = buildSalaryCertificateData(empNo);
        Context context = new Context();
        context.setVariable("data", data);

        String html = templateEngine.process(TEMPLATE, context);
        try {
            return reportRenderer.renderToPdf(html, List.of());
        } catch (Exception e) {
            log.warn("Gotenberg PDF rendering unavailable for Salary Certificate ({}), falling back to PDFBox: {}", empNo, e.getMessage());
            return renderPdfBoxFallback(data);
        }
    }

    /** Greedy word-wrap used by the PDFBox fallback for the disclaimer paragraph. */
    private List<String> wrapText(PDFont font, float fontSize, float maxWidth, String text) throws IOException {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = current.length() == 0 ? word : current + " " + word;
            float width = font.getStringWidth(candidate) / 1000f * fontSize;
            if (width > maxWidth && current.length() > 0) {
                lines.add(current.toString());
                current = new StringBuilder(word);
            } else {
                current = new StringBuilder(candidate);
            }
        }
        if (current.length() > 0) {
            lines.add(current.toString());
        }
        return lines;
    }

    private byte[] renderPdfBoxFallback(SalaryCertificateData data) {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);

            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                float y = 780;

                // Date
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 12);
                cs.newLineAtOffset(420, y);
                cs.showText("Date : " + data.getCertificateDate());
                cs.endText();

                // Title
                y -= 40;
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 15);
                cs.newLineAtOffset(200, y);
                cs.showText("SALARY CERTIFICATE");
                cs.endText();

                // Underline
                cs.setLineWidth(1.0f);
                cs.moveTo(195, y - 2);
                cs.lineTo(375, y - 2);
                cs.stroke();

                // Body text
                y -= 45;
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                cs.newLineAtOffset(50, y);
                cs.showText("Certified that " + data.getEmployeePrefix() + " " + data.getEmployeeName() + " is working in this concern as");
                cs.newLineAtOffset(0, -18);
                cs.showText(data.getDesignation() + " and " + data.getWageRateStatement());
                cs.endText();

                // Table Header
                y -= 45;
                float tableTop = y;
                cs.moveTo(50, tableTop);
                cs.lineTo(545, tableTop);
                cs.stroke();

                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 10);
                cs.newLineAtOffset(COL_PARTICULARS, tableTop - 14);
                cs.showText("Particulars");
                cs.newLineAtOffset(COL_SCALE - COL_PARTICULARS, 0);
                cs.showText("Scale");
                cs.newLineAtOffset(COL_EARNINGS - COL_SCALE, 0);
                cs.showText("Earnings");
                cs.newLineAtOffset(COL_DED_PARTICULARS - COL_EARNINGS, 0);
                cs.showText("Particulars");
                cs.newLineAtOffset(COL_DEDUCTION - COL_DED_PARTICULARS, 0);
                cs.showText("Deduction");
                cs.endText();

                cs.moveTo(50, tableTop - 20);
                cs.lineTo(545, tableTop - 20);
                cs.stroke();

                // Rows
                y = tableTop - 35;
                int maxRows = Math.max(data.getEarningsLines().size(), data.getDeductionLines().size());
                PDType1Font bodyFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
                for (int i = 0; i < maxRows; i++) {
                    // One text block per cell, placed absolutely.
                    //
                    // These rows used to be drawn as a chain of relative offsets, and the chain did
                    // not agree with the header: the deduction particulars was placed at x=280 while
                    // the header put that column at 335, so every deduction label was drawn on top of
                    // the earnings figure beside it ("9,2ESI5"). Worse, the offset was conditional on
                    // whether an earnings line existed on the same row, so the drift changed shape
                    // depending on the data. Absolute placement per cell cannot drift.
                    if (i < data.getEarningsLines().size()) {
                        SalaryCertificateData.LineItem earn = data.getEarningsLines().get(i);
                        drawText(cs, bodyFont, 10, COL_PARTICULARS, y, earn.getParticulars());
                        drawText(cs, bodyFont, 10, COL_SCALE,       y, earn.getScale());
                        drawText(cs, bodyFont, 10, COL_EARNINGS,    y, earn.getAmount());
                    }
                    if (i < data.getDeductionLines().size()) {
                        SalaryCertificateData.LineItem ded = data.getDeductionLines().get(i);
                        drawText(cs, bodyFont, 10, COL_DED_PARTICULARS, y, ded.getParticulars());
                        drawText(cs, bodyFont, 10, COL_DEDUCTION,       y, ded.getAmount());
                    }
                    y -= 18;
                }

                // Total line
                y -= 5;
                cs.moveTo(50, y);
                cs.lineTo(545, y);
                cs.stroke();

                y -= 14;
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 10);
                cs.newLineAtOffset(COL_PARTICULARS, y);
                cs.showText("Total");
                cs.newLineAtOffset(COL_SCALE - COL_PARTICULARS, 0);
                cs.showText(data.getTotalScale());
                cs.newLineAtOffset(COL_EARNINGS - COL_SCALE, 0);
                cs.showText(data.getTotalEarnings());
                cs.newLineAtOffset(COL_DED_PARTICULARS - COL_EARNINGS, 0);
                cs.showText("Total");
                cs.newLineAtOffset(COL_DEDUCTION - COL_DED_PARTICULARS, 0);
                cs.showText(data.getTotalDeductions());
                cs.endText();

                // Paid
                y -= 18;
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 10);
                cs.newLineAtOffset(COL_DED_PARTICULARS, y);
                cs.showText("Paid");
                cs.newLineAtOffset(COL_DEDUCTION - COL_DED_PARTICULARS, 0);
                cs.showText(data.getNetPaid());
                cs.endText();

                // Double line under paid
                cs.moveTo(465, y - 4);
                cs.lineTo(545, y - 4);
                cs.stroke();
                cs.moveTo(465, y - 6);
                cs.lineTo(545, y - 6);
                cs.stroke();

                // Important Note / Disclaimer box
                PDType1Font discFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
                float discTop = y - 30;
                List<String> discLines = wrapText(discFont, 8f, 485f, DISCLAIMER_BODY);
                float discHeight = 24f + (discLines.size() * 10f);
                cs.setNonStrokingColor(0.95f, 0.95f, 0.95f);
                cs.addRect(50, discTop - discHeight, 495, discHeight);
                cs.fill();
                cs.setNonStrokingColor(0f, 0f, 0f);
                cs.setLineWidth(0.7f);
                cs.addRect(50, discTop - discHeight, 495, discHeight);
                cs.stroke();

                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 9);
                cs.newLineAtOffset(55, discTop - 13);
                cs.showText(DISCLAIMER_TITLE);
                cs.endText();

                cs.beginText();
                cs.setFont(discFont, 8);
                cs.newLineAtOffset(55, discTop - 25);
                for (int i = 0; i < discLines.size(); i++) {
                    if (i > 0) {
                        cs.newLineAtOffset(0, -10);
                    }
                    cs.showText(discLines.get(i));
                }
                cs.endText();

                y = discTop - discHeight;

                // The company signs off first, on the right; the addressee follows BENEATH it on
                // the left.
                //
                // These two blocks used to be drawn at the same height (x=360 and x=50, both off
                // the same y), which put the employee's address level with the authorised
                // signature and read as though the employee had countersigned the certificate.
                // The Thymeleaf template — the primary renderer — was corrected; this fallback was
                // not, so the same certificate came out in two different shapes depending on
                // whether Gotenberg happened to be reachable. The addressee's y is now derived
                // from the bottom of the signature block rather than chosen independently, so the
                // two cannot drift back onto one line.
                float sigY = y - 35;
                float signatureBlockHeight = 64f;   // "For X," -> 50 -> name -> 14 -> title
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 10);
                cs.newLineAtOffset(360, sigY);
                cs.showText("For " + data.getCompanyName() + ",");
                cs.newLineAtOffset(0, -50);
                cs.showText(data.getSignatoryName());
                cs.newLineAtOffset(0, -14);
                cs.showText(data.getSignatoryTitle());
                cs.endText();

                float toY = sigY - signatureBlockHeight - 34;
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 10);
                cs.newLineAtOffset(50, toY);
                cs.showText("To");
                cs.newLineAtOffset(15, -16);
                cs.showText(data.getEmployeePrefix() + " " + data.getEmployeeName());
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 9);
                for (String addr : data.getRecipientAddressLines()) {
                    cs.newLineAtOffset(0, -14);
                    cs.showText(addr);
                }
                cs.endText();
            }

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            doc.save(baos);
            return baos.toByteArray();
        } catch (IOException e) {
            throw new RuntimeException("Failed to generate PDFBox fallback Salary Certificate", e);
        }
    }

    /**
     * Draws one string at an absolute position, as its own text block.
     *
     * PDFBox positions text relative to the current text matrix, so a row built as a chain of
     * newLineAtOffset calls accumulates every earlier column's width. Each cell getting its own
     * begin/end pair means a cell's position depends on nothing but its own column constant.
     */
    private static void drawText(org.apache.pdfbox.pdmodel.PDPageContentStream cs,
                                 PDFont font, float size, float x, float y, String text)
            throws java.io.IOException {
        if (text == null) return;
        cs.beginText();
        cs.setFont(font, size);
        cs.newLineAtOffset(x, y);
        cs.showText(text);
        cs.endText();
    }
}
