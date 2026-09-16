package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.SalaryCertificateData;
import com.jeevantech.payroll.entity.employee.*;
import com.jeevantech.payroll.entity.master.BenefitsNorms;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable;
import com.jeevantech.payroll.exception.EmployeeNotFoundException;
import com.jeevantech.payroll.repository.employee.*;
import com.jeevantech.payroll.repository.master.BenefitsNormsRepository;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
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
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class SalaryCertificateReportService {

    private static final String TEMPLATE = "reports/salary-certificate";
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final BigDecimal DAYS_26 = new BigDecimal("26");

    private final EmpMasterRepository empMasterRepository;
    private final EmpJobDetailRepository empJobDetailRepository;
    private final EmpContactDetailRepository empContactDetailRepository;
    private final EmpBenefitDetailRepository empBenefitDetailRepository;
    private final EmpSalaryAssignmentRepository empSalaryAssignmentRepository;
    private final MasterCompanyRepository masterCompanyRepository;
    private final BenefitsNormsRepository benefitsNormsRepository;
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

        // Break down salary components
        BigDecimal basicScale = BigDecimal.ZERO;
        BigDecimal daScale = BigDecimal.ZERO;
        BigDecimal hraScale = BigDecimal.ZERO;
        BigDecimal waAndIncentiveScale = BigDecimal.ZERO;
        BigDecimal otherScale = BigDecimal.ZERO;
        boolean hasVariables = false;

        if (assignment != null && assignment.getVariables() != null && !assignment.getVariables().isEmpty()) {
            for (SalaryAssignmentVariable v : assignment.getVariables()) {
                if (v.getVariable() != null && Integer.valueOf(2).equals(v.getVariable().getType())) {
                    continue; // skip deduction
                }
                hasVariables = true;
                String name = v.getVariableName() != null ? v.getVariableName().trim().toLowerCase() : "";
                BigDecimal amt = v.getCalculatedAmount() != null ? v.getCalculatedAmount() : BigDecimal.ZERO;

                if (name.contains("basic")) {
                    basicScale = basicScale.add(amt);
                } else if (name.equals("da") || name.contains("dearness")) {
                    daScale = daScale.add(amt);
                } else if (name.contains("hra") || name.contains("house rent")) {
                    hraScale = hraScale.add(amt);
                } else if (name.contains("wa") || name.contains("wash") || name.contains("incentive")) {
                    waAndIncentiveScale = waAndIncentiveScale.add(amt);
                } else {
                    otherScale = otherScale.add(amt);
                }
            }
        }

        if (!hasVariables && assignment != null && assignment.getBasicSalary() != null) {
            basicScale = assignment.getBasicSalary();
        }

        BigDecimal basicPlusDaScale = basicScale.add(daScale);

        // Earnings calculation
        BigDecimal basicPlusDaEarnings;
        BigDecimal hraEarnings;
        BigDecimal waAndIncentiveEarnings;
        BigDecimal otherEarnings;
        BigDecimal totalScale;
        BigDecimal totalEarnings;
        String wageRateStatement;

        DecimalFormat dfInt = new DecimalFormat("#,##0");
        DecimalFormat dfMoney = new DecimalFormat("#,##0.0");

        if (isWorker) {
            // Daily rate contracted; Monthly earnings = daily scale * 26
            basicPlusDaEarnings = basicPlusDaScale.multiply(DAYS_26).setScale(1, RoundingMode.HALF_UP);
            hraEarnings = hraScale.multiply(DAYS_26).setScale(1, RoundingMode.HALF_UP);
            waAndIncentiveEarnings = waAndIncentiveScale.multiply(DAYS_26).setScale(1, RoundingMode.HALF_UP);
            otherEarnings = otherScale.multiply(DAYS_26).setScale(1, RoundingMode.HALF_UP);

            totalScale = basicPlusDaScale.add(hraScale).add(waAndIncentiveScale).add(otherScale);
            totalEarnings = basicPlusDaEarnings.add(hraEarnings).add(waAndIncentiveEarnings).add(otherEarnings);

            wageRateStatement = "getting wages Rs." + dfInt.format(totalScale) + "/- Per Day.";
        } else {
            // Monthly rate contracted
            totalEarnings = basicPlusDaScale.add(hraScale).add(waAndIncentiveScale).add(otherScale);
            basicPlusDaEarnings = basicPlusDaScale.setScale(1, RoundingMode.HALF_UP);
            hraEarnings = hraScale.setScale(1, RoundingMode.HALF_UP);
            waAndIncentiveEarnings = waAndIncentiveScale.setScale(1, RoundingMode.HALF_UP);
            otherEarnings = otherScale.setScale(1, RoundingMode.HALF_UP);

            totalScale = totalEarnings;

            wageRateStatement = "getting Salary Rs." + dfInt.format(totalEarnings) + "/- Per Month.";
        }

        // 6. ESI & PF Deductions
        boolean isEsiEligible = benefit != null && Boolean.TRUE.equals(benefit.getIsEsi());
        boolean isPfEligible = benefit != null && Boolean.TRUE.equals(benefit.getIsPf());

        BigDecimal esiRate = benefitsNormsRepository.findByBenefitNameIgnoreCase("ESI")
                .map(BenefitsNorms::getEmployeeContribution)
                .orElse(new BigDecimal("0.75"));

        BigDecimal pfRate = benefitsNormsRepository.findByBenefitNameIgnoreCase("PF")
                .map(BenefitsNorms::getEmployeeContribution)
                .orElse(new BigDecimal("12.00"));

        BigDecimal esiAmount = BigDecimal.ZERO;
        if (isEsiEligible && totalEarnings.compareTo(BigDecimal.ZERO) > 0) {
            // ESI base is gross earnings
            BigDecimal rawEsi = totalEarnings.multiply(esiRate).divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP);
            // Requirement 5: ESI displayed as rounded whole number (e.g. 79.0)
            esiAmount = rawEsi.setScale(0, RoundingMode.HALF_UP).setScale(1, RoundingMode.HALF_UP);
        } else {
            esiAmount = BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
        }

        BigDecimal pfAmount = BigDecimal.ZERO;
        if (isPfEligible && basicPlusDaEarnings.compareTo(BigDecimal.ZERO) > 0) {
            // PF base is Basic + DA
            BigDecimal rawPf = basicPlusDaEarnings.multiply(pfRate).divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP);
            // Requirement 5: PF displayed as decimal value (e.g. 817.0)
            pfAmount = rawPf.setScale(1, RoundingMode.HALF_UP);
        } else {
            pfAmount = BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
        }

        BigDecimal totalDeductions = esiAmount.add(pfAmount).setScale(1, RoundingMode.HALF_UP);
        BigDecimal netPaid = totalEarnings.subtract(totalDeductions).setScale(1, RoundingMode.HALF_UP);

        // Build earnings lines
        List<SalaryCertificateData.LineItem> earningsLines = new ArrayList<>();
        earningsLines.add(SalaryCertificateData.LineItem.builder()
                .particulars("Basic+DA")
                .scale(formatScale(basicPlusDaScale, isWorker))
                .amount(dfMoney.format(basicPlusDaEarnings))
                .build());

        earningsLines.add(SalaryCertificateData.LineItem.builder()
                .particulars("HRA")
                .scale(formatScale(hraScale, isWorker))
                .amount(dfMoney.format(hraEarnings))
                .build());

        earningsLines.add(SalaryCertificateData.LineItem.builder()
                .particulars("WA & Incentive")
                .scale(formatScale(waAndIncentiveScale, isWorker))
                .amount(dfMoney.format(waAndIncentiveEarnings))
                .build());

        if (otherScale.compareTo(BigDecimal.ZERO) > 0) {
            earningsLines.add(SalaryCertificateData.LineItem.builder()
                    .particulars("Other")
                    .scale(formatScale(otherScale, isWorker))
                    .amount(dfMoney.format(otherEarnings))
                    .build());
        }

        // Build deduction lines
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
                .signatoryName("(P. Ashok Kumar)")
                .signatoryTitle("Authorized Signatory")
                .recipientAddressLines(addressLines)
                .build();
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
                cs.newLineAtOffset(55, tableTop - 14);
                cs.showText("Particulars");
                cs.newLineAtOffset(130, 0);
                cs.showText("Scale");
                cs.newLineAtOffset(65, 0);
                cs.showText("Earnings");
                cs.newLineAtOffset(85, 0);
                cs.showText("Particulars");
                cs.newLineAtOffset(125, 0);
                cs.showText("Deduction");
                cs.endText();

                cs.moveTo(50, tableTop - 20);
                cs.lineTo(545, tableTop - 20);
                cs.stroke();

                // Rows
                y = tableTop - 35;
                int maxRows = Math.max(data.getEarningsLines().size(), data.getDeductionLines().size());
                for (int i = 0; i < maxRows; i++) {
                    cs.beginText();
                    cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                    if (i < data.getEarningsLines().size()) {
                        SalaryCertificateData.LineItem earn = data.getEarningsLines().get(i);
                        cs.newLineAtOffset(55, y);
                        cs.showText(earn.getParticulars());
                        cs.newLineAtOffset(135, 0);
                        cs.showText(earn.getScale());
                        cs.newLineAtOffset(75, 0);
                        cs.showText(earn.getAmount());
                    }
                    if (i < data.getDeductionLines().size()) {
                        SalaryCertificateData.LineItem ded = data.getDeductionLines().get(i);
                        cs.newLineAtOffset(280 - (i < data.getEarningsLines().size() ? 265 : 0), 0);
                        cs.showText(ded.getParticulars());
                        cs.newLineAtOffset(125, 0);
                        cs.showText(ded.getAmount());
                    }
                    cs.endText();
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
                cs.newLineAtOffset(55, y);
                cs.showText("Total");
                cs.newLineAtOffset(135, 0);
                cs.showText(data.getTotalScale());
                cs.newLineAtOffset(75, 0);
                cs.showText(data.getTotalEarnings());
                cs.newLineAtOffset(80, 0);
                cs.showText("Total");
                cs.newLineAtOffset(125, 0);
                cs.showText(data.getTotalDeductions());
                cs.endText();

                // Paid
                y -= 18;
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 10);
                cs.newLineAtOffset(345, y);
                cs.showText("Paid");
                cs.newLineAtOffset(125, 0);
                cs.showText(data.getNetPaid());
                cs.endText();

                // Double line under paid
                cs.moveTo(465, y - 4);
                cs.lineTo(545, y - 4);
                cs.stroke();
                cs.moveTo(465, y - 6);
                cs.lineTo(545, y - 6);
                cs.stroke();

                // Signatory on Right
                float sigY = y - 55;
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 10);
                cs.newLineAtOffset(360, sigY);
                cs.showText("For " + data.getCompanyName() + ",");
                cs.newLineAtOffset(0, -50);
                cs.showText(data.getSignatoryName());
                cs.newLineAtOffset(0, -14);
                cs.showText(data.getSignatoryTitle());
                cs.endText();

                // To address on Left
                float toY = y - 60;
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
}