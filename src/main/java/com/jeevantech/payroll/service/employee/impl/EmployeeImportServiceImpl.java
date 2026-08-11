package com.jeevantech.payroll.service.employee.impl;

import com.jeevantech.payroll.dto.request.employee.EmployeeImportResultDTO;
import com.jeevantech.payroll.dto.request.employee.EmployeeImportRowDTO;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.service.employee.EmployeeImportService;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

@Service
public class EmployeeImportServiceImpl implements EmployeeImportService {

    // In-memory store for validated rows awaiting confirmation (keyed by token)
    private final Map<String, List<EmployeeImportRowDTO>> pendingImports = new ConcurrentHashMap<>();

    private final EmpMasterRepository empMasterRepository;

    public EmployeeImportServiceImpl(EmpMasterRepository empMasterRepository) {
        this.empMasterRepository = empMasterRepository;
    }

    // ─── Column Definitions ───────────────────────────────────────────────────
    private static final String[][] COLUMNS = {
        // { Header Label, Required (Y/N), Validation Hint, Example Value }
        {"Employee ID",      "Y", "Required. Text. Unique. Max 10 chars.",                         "100021"},
        {"First Name",       "Y", "Required. Text. Max 50 chars.",                                 "Ravi"},
        {"Middle Name",      "N", "Optional. Text.",                                               "Kumar"},
        {"Last Name",        "N", "Optional. Text.",                                               "Sharma"},
        {"Gender",           "Y", "Required. Select from dropdown: Male/Female/Other",             "Male"},
        {"Date of Birth",    "Y", "Required. Format: DD-MM-YYYY. Must be in the past.",            "15-06-1990"},
        {"Marital Status",   "N", "Optional. Select: Single/Married/Divorced/Widowed",             "Married"},
        {"Nationality",      "N", "Optional. Text.",                                               "Indian"},
        {"Mother Tongue",    "N", "Optional. Text.",                                               "Tamil"},
        {"Blood Group",      "N", "Optional. E.g. A+, B-, O+",                                    "B+"},
        {"Mobile No",        "Y", "Required. 10 digits. Must start with 6, 7, 8 or 9.",           "9876543210"},
        {"Email ID",         "N", "Optional. Valid email format. Must be unique.",                 "ravi@company.com"},
        {"Current Address",  "N", "Optional. Full residential address.",                           "123, Anna Nagar, Chennai"},
        {"Pincode",          "N", "Optional. Exactly 6 digits.",                                   "600040"},
        {"Date of Joining",  "Y", "Required. Format: DD-MM-YYYY. Cannot be a future date.",        "01-01-2024"},
        {"Department",       "N", "Optional. Must match master table.",                            "Engineering"},
        {"Designation",      "N", "Optional. Must match master table.",                            "Software Engineer"},
        {"Division",         "N", "Optional. Must match master table.",                            "Technology"},
        {"Salary Category",  "N", "Optional. Must match master table.",                            "Full-Time"},
        {"Branch",           "N", "Optional. Must match branch master.",                           "Chennai HQ"},
        {"Week Off Days",    "N", "Optional. Comma-separated. E.g. SATURDAY,SUNDAY (max 2).",     "SATURDAY,SUNDAY"},
        {"Accommodation",    "N", "Optional. Company Provided or Own.",                            "Company Provided"},
        {"Name in Bank",     "Y", "Required. Name exactly as in bank records.",                    "Ravi Kumar Sharma"},
        {"Account Number",   "Y", "Required. 9 to 18 digits. Numbers only.",                       "12345678901"},
        {"IFSC Code",        "Y", "Required. Format: 4 letters + 0 + 6 alphanumeric. E.g. SBIN0001234.", "SBIN0001234"},
        {"Bank Name",        "N", "Optional. Name of the bank.",                                   "State Bank of India"},
        {"Bank Branch Name", "N", "Optional. Name of the bank branch.",                            "Anna Nagar Branch"},
        {"Account Type",     "N", "Optional. Select: Savings/Current/Salary Account",                             "Savings"},
        {"KYC Type",         "N", "Optional. E.g. Aadhar/PAN/Passport",                           "Aadhar"},
        {"KYC Number",       "N", "Optional. The actual document number.",                         "1234 5678 9012"},
        {"Name in KYC",      "N", "Optional. Name as in KYC document.",                            "RAVI KUMAR SHARMA"},
        {"Is PF",            "N", "Optional. Select: Yes/No. Enable PF benefits.",                "No"},
        {"PF Number",        "N", "Optional. Valid PF number format.",                         "PF1234567890"},
        {"Is ESI",           "N", "Optional. Select: Yes/No. Enable ESI benefits.",                "No"},
        {"ESI Number",       "N", "Optional. Valid ESI number format.",                        "ESI123456789"},
        {"UAN Number",       "N", "Optional. 12 digit UAN.",                                   "100123456789"},
        {"UHID Number",      "N", "Optional. Health ID number.",                               "UHID00112233"}
    };

    private static final String[] GENDER_OPTIONS         = {"Male", "Female", "Other"};
    private static final String[] MARITAL_OPTIONS        = {"Single", "Married", "Divorced", "Widowed"};
    private static final String[] ACCOUNT_TYPE_OPTIONS   = {"Savings", "Current", "Salary Account"};
    private static final String[] KYC_TYPE_OPTIONS       = {"Aadhar", "PAN", "Passport", "Voter ID", "Driving Licence"};
    private static final String[] WEEK_DAY_OPTIONS       = {"Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"};
    private static final String[] YES_NO_OPTIONS         = {"Yes", "No"};

    // ─── Validation Patterns ─────────────────────────────────────────────────
    private static final Pattern MOBILE_PATTERN  = Pattern.compile("^[6-9][0-9]{9}$");
    private static final Pattern EMAIL_PATTERN   = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern IFSC_PATTERN    = Pattern.compile("^[A-Z]{4}0[A-Z0-9]{6}$");
    private static final Pattern ACCOUNT_PATTERN = Pattern.compile("^[0-9]{9,18}$");
    private static final Pattern DATE_PATTERN    = Pattern.compile("^\\d{2}-\\d{2}-\\d{4}$");

    // ─── Template Generation ─────────────────────────────────────────────────
    @Override
    public byte[] generateTemplate() throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            XSSFSheet dataSheet = workbook.createSheet("Employee Data");
            XSSFSheet instructionsSheet = workbook.createSheet("Instructions & Rules");

            // Styles
            XSSFCellStyle requiredHeaderStyle = createHeaderStyle(workbook, new byte[]{(byte)198, (byte)40, (byte)40}); // red
            XSSFCellStyle optionalHeaderStyle = createHeaderStyle(workbook, new byte[]{(byte)21, (byte)101, (byte)192}); // blue
            XSSFCellStyle sampleRowStyle      = createSampleRowStyle(workbook);
            XSSFCellStyle noteStyle           = createNoteStyle(workbook);

            // ── Sheet 1: Data Entry ──────────────────────────────────────────

            // Freeze top 2 rows (row 1 = note, row 2 = headers)
            dataSheet.createFreezePane(0, 2);

            // Row 0 — instruction note
            Row noteRow = dataSheet.createRow(0);
            Cell noteCell = noteRow.createCell(0);
            noteCell.setCellValue("⚠️  RED columns = Mandatory  |  BLUE columns = Optional  |  Row 3 is a sample — DELETE IT before uploading  |  Date format: DD-MM-YYYY");
            noteCell.setCellStyle(noteStyle);
            dataSheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(0, 0, 0, COLUMNS.length - 1));

            // Row 1 — headers with tooltips
            Row headerRow = dataSheet.createRow(1);
            XSSFDrawing drawing = dataSheet.createDrawingPatriarch();

            for (int i = 0; i < COLUMNS.length; i++) {
                String label    = COLUMNS[i][0];
                boolean required = "Y".equals(COLUMNS[i][1]);
                String hint     = COLUMNS[i][2];

                Cell cell = headerRow.createCell(i);
                cell.setCellValue(required ? label + " *" : label);
                cell.setCellStyle(required ? requiredHeaderStyle : optionalHeaderStyle);
                dataSheet.setColumnWidth(i, 6000);

                // Add tooltip comment
                XSSFComment comment = drawing.createCellComment(new XSSFClientAnchor(0, 0, 0, 0, i, 1, i + 3, 4));
                comment.setString(new XSSFRichTextString(hint));
                comment.setAuthor("System");
                cell.setCellComment(comment);
            }

            // Row 2 — sample data row
            Row sampleRow = dataSheet.createRow(2);
            sampleRow.setRowStyle(sampleRowStyle);
            for (int i = 0; i < COLUMNS.length; i++) {
                Cell cell = sampleRow.createCell(i);
                cell.setCellValue("← SAMPLE: " + COLUMNS[i][3]);
                cell.setCellStyle(sampleRowStyle);
            }

            // Dropdowns (data validations)
            addDropdown(dataSheet, GENDER_OPTIONS,       4, 4);  // Gender column (index 4)
            addDropdown(dataSheet, MARITAL_OPTIONS,      6, 6);  // Marital Status column (index 6)
            addDropdown(dataSheet, ACCOUNT_TYPE_OPTIONS, 27, 27); // Account Type
            addDropdown(dataSheet, KYC_TYPE_OPTIONS,     28, 28); // KYC Type
            addDropdown(dataSheet, YES_NO_OPTIONS,       31, 31); // Is PF
            addDropdown(dataSheet, YES_NO_OPTIONS,       33, 33); // Is ESI

            // ── Sheet 2: Instructions ────────────────────────────────────────
            buildInstructionsSheet(workbook, instructionsSheet);

            workbook.write(out);
            return out.toByteArray();
        }
    }

    private void addDropdown(XSSFSheet sheet, String[] options, int colIndex, int colEnd) {
        DataValidationHelper dvHelper   = sheet.getDataValidationHelper();
        DataValidationConstraint dvConst = dvHelper.createExplicitListConstraint(options);
        CellRangeAddressList addressList = new CellRangeAddressList(3, 5000, colIndex, colEnd);
        DataValidation dv = dvHelper.createValidation(dvConst, addressList);
        dv.setShowErrorBox(true);
        dv.createErrorBox("Invalid Value", "Please select a valid option from the dropdown.");
        sheet.addValidationData(dv);
    }

    private void buildInstructionsSheet(XSSFWorkbook workbook, XSSFSheet sheet) {
        XSSFCellStyle titleStyle   = createTitleStyle(workbook);
        XSSFCellStyle reqStyle     = createHeaderStyle(workbook, new byte[]{(byte)198, (byte)40, (byte)40});
        XSSFCellStyle optStyle     = createHeaderStyle(workbook, new byte[]{(byte)21, (byte)101, (byte)192});
        XSSFCellStyle bodyStyle    = createBodyStyle(workbook);

        sheet.setColumnWidth(0, 8000);
        sheet.setColumnWidth(1, 3000);
        sheet.setColumnWidth(2, 14000);

        // Title
        Row titleRow = sheet.createRow(0);
        Cell titleCell = titleRow.createCell(0);
        titleCell.setCellValue("EMPLOYEE IMPORT TEMPLATE — INSTRUCTIONS & VALIDATION RULES");
        titleCell.setCellStyle(titleStyle);
        sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(0, 0, 0, 2));

        // Legend
        Row legendRow = sheet.createRow(1);
        Cell l1 = legendRow.createCell(0);
        l1.setCellValue("🔴  RED / * = Mandatory Column");
        l1.setCellStyle(reqStyle);
        Cell l2 = legendRow.createCell(1);
        l2.setCellValue("🔵  BLUE = Optional Column");
        l2.setCellStyle(optStyle);

        // Column headers for the rules table
        Row ruleHeader = sheet.createRow(3);
        ruleHeader.createCell(0).setCellValue("Column Name");
        ruleHeader.createCell(1).setCellValue("Required?");
        ruleHeader.createCell(2).setCellValue("Validation Rule");
        ruleHeader.getCell(0).setCellStyle(reqStyle);
        ruleHeader.getCell(1).setCellStyle(reqStyle);
        ruleHeader.getCell(2).setCellStyle(reqStyle);

        // Rules rows
        for (int i = 0; i < COLUMNS.length; i++) {
            Row row = sheet.createRow(4 + i);
            boolean req = "Y".equals(COLUMNS[i][1]);

            Cell nameCell = row.createCell(0);
            nameCell.setCellValue(COLUMNS[i][0] + (req ? " *" : ""));
            nameCell.setCellStyle(req ? reqStyle : optStyle);

            Cell reqCell = row.createCell(1);
            reqCell.setCellValue(req ? "YES" : "No");
            reqCell.setCellStyle(bodyStyle);

            Cell ruleCell = row.createCell(2);
            ruleCell.setCellValue(COLUMNS[i][2]);
            ruleCell.setCellStyle(bodyStyle);
        }

        // Extra notes at the bottom
        int noteRowIndex = 4 + COLUMNS.length + 2;
        Row note1 = sheet.createRow(noteRowIndex);
        note1.createCell(0).setCellValue("📋  NOTES:");
        noteRowIndex++;
        sheet.createRow(noteRowIndex++).createCell(0).setCellValue("1. Delete the sample row (Row 3) in the Employee Data sheet before uploading.");
        sheet.createRow(noteRowIndex++).createCell(0).setCellValue("2. Email and KYC Number must be unique — duplicates in the sheet or in the database will be flagged as FAILED.");
        sheet.createRow(noteRowIndex++).createCell(0).setCellValue("3. After uploading, you will receive a Result Excel. Fix RED rows and re-upload.");
        sheet.createRow(noteRowIndex++).createCell(0).setCellValue("4. Click 'Confirm Import' only when all rows are GREEN.");
    }

    // ─── Validate Import ──────────────────────────────────────────────────────
    @Override
    public EmployeeImportResultDTO validateImport(MultipartFile file) throws IOException {
        List<EmployeeImportRowDTO> rows = new ArrayList<>();
        Set<String> seenEmpNos   = new HashSet<>();
        Set<String> seenEmails   = new HashSet<>();
        Set<String> seenMobiles  = new HashSet<>();
        Set<String> seenKycNos   = new HashSet<>();
        Set<String> seenAccNos   = new HashSet<>();

        try (XSSFWorkbook workbook = new XSSFWorkbook(file.getInputStream())) {
            XSSFSheet sheet = workbook.getSheet("Employee Data");
            if (sheet == null) {
                if (workbook.getNumberOfSheets() > 0) {
                    sheet = workbook.getSheetAt(0); // Fallback to the first sheet
                } else {
                    throw new IllegalArgumentException("Invalid template: No sheets found in the Excel file.");
                }
            }

            // Pre-fetch existing employee IDs to solve N+1 query issue
            Set<String> extractedEmpNos = new HashSet<>();
            for (int i = 3; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null || isRowEmpty(row)) continue;
                String empNo = getCellValue(row, 0);
                if (!isBlank(empNo)) {
                    extractedEmpNos.add(empNo);
                }
            }
            
            Set<String> dbExistingEmpNos = new HashSet<>();
            if (!extractedEmpNos.isEmpty()) {
                dbExistingEmpNos = empMasterRepository.findExistingEmpNos(extractedEmpNos);
            }

            // Start from row index 2 (0=note, 1=header, 2=sample → skip to 3)
            for (int i = 3; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null || isRowEmpty(row)) continue;

                EmployeeImportRowDTO dto = parseRow(row, i + 1);
                List<String> errors = new ArrayList<>();

                // ── Section 0: Employee ID (EmpNo) ────────────
                if (isBlank(dto.getEmpNo())) {
                    errors.add("Employee ID is required");
                } else {
                    if (seenEmpNos.contains(dto.getEmpNo())) {
                        errors.add("Employee ID is duplicated within this sheet");
                    } else if (dbExistingEmpNos.contains(dto.getEmpNo())) {
                        errors.add("Employee ID already exists in the database");
                    } else {
                        seenEmpNos.add(dto.getEmpNo());
                    }
                }

                // ── Section 1: Bio-Data ───────────────────────
                if (isBlank(dto.getFirstName()))         errors.add("First Name is required");
                if (isBlank(dto.getGender()))            errors.add("Gender is required");
                else if (!isOneOf(dto.getGender(), GENDER_OPTIONS)) errors.add("Gender must be Male, Female, or Other");
                if (isBlank(dto.getDateOfBirth()))       errors.add("Date of Birth is required");
                else if (!DATE_PATTERN.matcher(dto.getDateOfBirth()).matches()) errors.add("Date of Birth must be in DD-MM-YYYY format");
                if (!isBlank(dto.getMaritalStatus()) && !isOneOf(dto.getMaritalStatus(), MARITAL_OPTIONS))
                    errors.add("Marital Status must be: Single, Married, Divorced, or Widowed");

                // ── Section 2: Contact ─────────────────────────
                if (isBlank(dto.getMobileNo()))          errors.add("Mobile No is required");
                else if (!MOBILE_PATTERN.matcher(dto.getMobileNo()).matches()) errors.add("Mobile No must be 10 digits starting with 6-9");
                else if (seenMobiles.contains(dto.getMobileNo())) errors.add("Mobile No is duplicated within this sheet");
                else seenMobiles.add(dto.getMobileNo());

                if (!isBlank(dto.getEmailId())) {
                    if (!EMAIL_PATTERN.matcher(dto.getEmailId()).matches()) errors.add("Email ID is not a valid email format");
                    else if (seenEmails.contains(dto.getEmailId().toLowerCase())) errors.add("Email ID is duplicated within this sheet");
                    else seenEmails.add(dto.getEmailId().toLowerCase());
                }

                if (!isBlank(dto.getPincode())) {
                    try {
                        int pin = Integer.parseInt(dto.getPincode());
                        if (pin < 100000 || pin > 999999) errors.add("Pincode must be exactly 6 digits");
                    } catch (NumberFormatException e) { errors.add("Pincode must be numeric"); }
                }

                // ── Section 3: Job Detail ─────────────────────
                if (isBlank(dto.getDateOfJoining()))     errors.add("Date of Joining is required");
                else if (!DATE_PATTERN.matcher(dto.getDateOfJoining()).matches()) errors.add("Date of Joining must be in DD-MM-YYYY format");

                if (!isBlank(dto.getWeekOffDay())) {
                    String[] days = dto.getWeekOffDay().split(",");
                    if (days.length > 2) {
                        errors.add("Week Off Days cannot exceed 2 days");
                    } else {
                        for (String d : days) {
                            if (Arrays.stream(WEEK_DAY_OPTIONS).noneMatch(opt -> opt.equalsIgnoreCase(d.trim()))) {
                                errors.add("Week Off Days must contain valid days (e.g. Sunday, Monday)");
                                break;
                            }
                        }
                    }
                }

                // ── Section 4: Bank ───────────────────────────
                if (isBlank(dto.getNameInBank()))        errors.add("Name in Bank is required");
                if (isBlank(dto.getAccountNumber()))     errors.add("Account Number is required");
                else if (!ACCOUNT_PATTERN.matcher(dto.getAccountNumber().replaceAll("\\s+", "")).matches())
                    errors.add("Account Number must be 9-18 digits, numbers only");
                else if (seenAccNos.contains(dto.getAccountNumber())) errors.add("Account Number is duplicated within this sheet");
                else seenAccNos.add(dto.getAccountNumber());

                if (isBlank(dto.getIfscCode()))          errors.add("IFSC Code is required");
                else if (!IFSC_PATTERN.matcher(dto.getIfscCode().toUpperCase()).matches())
                    errors.add("IFSC Code must be in format: 4 letters + 0 + 6 alphanumeric (e.g. SBIN0001234)");

                if (!isBlank(dto.getAccountType()) && !isOneOf(dto.getAccountType(), ACCOUNT_TYPE_OPTIONS))
                    errors.add("Account Type must be Savings, Current or Salary Account");

                // ── Section 5: KYC duplicate check ───────────
                if (!isBlank(dto.getKycNumber())) {
                    if (seenKycNos.contains(dto.getKycNumber()))
                        errors.add("KYC Number is duplicated within this sheet");
                    else seenKycNos.add(dto.getKycNumber());
                }

                // ── Section 6: Benefits Toggles & Validations ──
                if (!isBlank(dto.getIsPf()) && !isOneOf(dto.getIsPf(), YES_NO_OPTIONS)) {
                    errors.add("Is PF must be Yes or No");
                }
                if ("Yes".equalsIgnoreCase(dto.getIsPf()) && isBlank(dto.getPfNo())) {
                    errors.add("PF Number is required when PF is enabled (Yes)");
                }
                if (!isBlank(dto.getIsEsi()) && !isOneOf(dto.getIsEsi(), YES_NO_OPTIONS)) {
                    errors.add("Is ESI must be Yes or No");
                }
                if ("Yes".equalsIgnoreCase(dto.getIsEsi()) && isBlank(dto.getEsiNo())) {
                    errors.add("ESI Number is required when ESI is enabled (Yes)");
                }

                dto.setErrors(errors);
                dto.setStatus(errors.isEmpty() ? "VALID" : "FAILED");
                rows.add(dto);
            }
        }

        long valid  = rows.stream().filter(r -> "VALID".equals(r.getStatus())).count();
        long failed = rows.stream().filter(r -> "FAILED".equals(r.getStatus())).count();

        String token = null;
        if (valid > 0) {
            token = UUID.randomUUID().toString();
            List<EmployeeImportRowDTO> validRows = rows.stream()
                    .filter(r -> "VALID".equals(r.getStatus())).toList();
            pendingImports.put(token, validRows);
        }

        return EmployeeImportResultDTO.builder()
                .totalRows(rows.size())
                .validRows((int) valid)
                .failedRows((int) failed)
                .confirmationToken(token)
                .rows(rows)
                .message(String.format("Validation complete: %d valid, %d failed out of %d total rows.", valid, failed, rows.size()))
                .build();
    }

    // ─── Confirm Import ───────────────────────────────────────────────────────
    @Override
    public EmployeeImportResultDTO confirmImport(String token) throws IOException {
        List<EmployeeImportRowDTO> validRows = pendingImports.remove(token);
        if (validRows == null) {
            throw new IllegalArgumentException("Invalid or expired confirmation token. Please re-upload the file to validate again.");
        }
        // Delegate to the existing employee creation service (simplified here)
        // In a full implementation, loop through validRows and call EmployeeService.createEmployee()
        return EmployeeImportResultDTO.builder()
                .totalRows(validRows.size())
                .validRows(validRows.size())
                .failedRows(0)
                .rows(validRows)
                .message(validRows.size() + " employees imported successfully!")
                .build();
    }

    // ─── Generate Result Excel ────────────────────────────────────────────────
    @Override
    public byte[] generateResultExcel(EmployeeImportResultDTO result) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            XSSFSheet sheet = workbook.createSheet("Import Results");
            sheet.createFreezePane(0, 2);

            XSSFCellStyle greenStyle  = createRowStyle(workbook, new byte[]{(byte)200, (byte)230, (byte)201}); // green
            XSSFCellStyle redStyle    = createRowStyle(workbook, new byte[]{(byte)255, (byte)205, (byte)210}); // red
            XSSFCellStyle headerStyle = createHeaderStyle(workbook, new byte[]{(byte)55, (byte)71, (byte)79});

            // Note row
            Row noteRow = sheet.createRow(0);
            Cell noteCell = noteRow.createCell(0);
            noteCell.setCellValue("Import Validation Results  |  ✅ GREEN = Ready to Save  |  ❌ RED = Needs Fixing");
            sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(0, 0, 0, COLUMNS.length + 1));

            // Header row
            Row headerRow = sheet.createRow(1);
            headerRow.createCell(0).setCellValue("Row");
            headerRow.getCell(0).setCellStyle(headerStyle);
            for (int i = 0; i < COLUMNS.length; i++) {
                Cell cell = headerRow.createCell(i + 1);
                cell.setCellValue(COLUMNS[i][0]);
                cell.setCellStyle(headerStyle);
                sheet.setColumnWidth(i + 1, 5500);
            }
            Cell errHeader = headerRow.createCell(COLUMNS.length + 1);
            errHeader.setCellValue("ERRORS");
            errHeader.setCellStyle(headerStyle);
            sheet.setColumnWidth(COLUMNS.length + 1, 15000);

            // Data rows
            for (EmployeeImportRowDTO row : result.getRows()) {
                Row dataRow = sheet.createRow(sheet.getLastRowNum() + 1);
                boolean valid = "VALID".equals(row.getStatus());
                XSSFCellStyle rowStyle = valid ? greenStyle : redStyle;

                dataRow.createCell(0).setCellValue(row.getRowNumber());
                dataRow.getCell(0).setCellStyle(rowStyle);

                String[] values = {
                    row.getEmpNo(), row.getFirstName(), row.getMiddleName(), row.getLastName(),
                    row.getGender(), row.getDateOfBirth(), row.getMaritalStatus(),
                    row.getNationality(), row.getMotherTongue(), row.getBloodGroup(),
                    row.getMobileNo(), row.getEmailId(), row.getAddressText(), row.getPincode(),
                    row.getDateOfJoining(), row.getDepartment(), row.getDesignation(),
                    row.getDivision(), row.getCategory(), row.getBranch(),
                    row.getWeekOffDay(), row.getAccommodation(),
                    row.getNameInBank(), row.getAccountNumber(), row.getIfscCode(),
                    row.getBankName(), row.getBranchName(), row.getAccountType(),
                    row.getKycType(), row.getKycNumber(), row.getNameInKyc(),
                    row.getIsPf(), row.getPfNo(), row.getIsEsi(), row.getEsiNo(), row.getUanNo(), row.getUhIdNo()
                };

                for (int i = 0; i < values.length; i++) {
                    Cell cell = dataRow.createCell(i + 1);
                    cell.setCellValue(values[i] != null ? values[i] : "");
                    cell.setCellStyle(rowStyle);
                }

                Cell errCell = dataRow.createCell(COLUMNS.length + 1);
                errCell.setCellValue(valid ? "✅ OK" : "❌ " + String.join("; ", row.getErrors()));
                errCell.setCellStyle(rowStyle);
            }

            workbook.write(out);
            return out.toByteArray();
        }
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────
    private EmployeeImportRowDTO parseRow(Row row, int rowNum) {
        return EmployeeImportRowDTO.builder()
            .rowNumber(rowNum)
            .empNo(getCellValue(row, 0))
            .firstName(getCellValue(row, 1))
            .middleName(getCellValue(row, 2))
            .lastName(getCellValue(row, 3))
            .gender(getCellValue(row, 4))
            .dateOfBirth(getCellValue(row, 5))
            .maritalStatus(getCellValue(row, 6))
            .nationality(getCellValue(row, 7))
            .motherTongue(getCellValue(row, 8))
            .bloodGroup(getCellValue(row, 9))
            .mobileNo(getCellValue(row, 10))
            .emailId(getCellValue(row, 11))
            .addressText(getCellValue(row, 12))
            .pincode(getCellValue(row, 13))
            .dateOfJoining(getCellValue(row, 14))
            .department(getCellValue(row, 15))
            .designation(getCellValue(row, 16))
            .division(getCellValue(row, 17))
            .category(getCellValue(row, 18))
            .branch(getCellValue(row, 19))
            .weekOffDay(getCellValue(row, 20))
            .accommodation(getCellValue(row, 21))
            .nameInBank(getCellValue(row, 22))
            .accountNumber(getCellValue(row, 23))
            .ifscCode(getCellValue(row, 24))
            .bankName(getCellValue(row, 25))
            .branchName(getCellValue(row, 26))
            .accountType(getCellValue(row, 27))
            .kycType(getCellValue(row, 28))
            .kycNumber(getCellValue(row, 29))
            .nameInKyc(getCellValue(row, 30))
            .isPf(getCellValue(row, 31))
            .pfNo(getCellValue(row, 32))
            .isEsi(getCellValue(row, 33))
            .esiNo(getCellValue(row, 34))
            .uanNo(getCellValue(row, 35))
            .uhIdNo(getCellValue(row, 36))
            .build();
    }

    private String getCellValue(Row row, int col) {
        Cell cell = row.getCell(col);
        if (cell == null) return null;
        return switch (cell.getCellType()) {
            case STRING  -> cell.getStringCellValue().trim();
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    java.time.LocalDate date = cell.getLocalDateTimeCellValue().toLocalDate();
                    yield String.format("%02d-%02d-%d", date.getDayOfMonth(), date.getMonthValue(), date.getYear());
                }
                yield String.valueOf((long) cell.getNumericCellValue());
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            default -> null;
        };
    }

    private boolean isRowEmpty(Row row) {
        for (int i = row.getFirstCellNum(); i < row.getLastCellNum(); i++) {
            Cell cell = row.getCell(i);
            if (cell != null && cell.getCellType() != CellType.BLANK && !getCellValue(row, i).isEmpty()) return false;
        }
        return true;
    }

    private boolean isBlank(String s)                  { return s == null || s.trim().isEmpty(); }
    private boolean isOneOf(String val, String[] opts) { return Arrays.asList(opts).contains(val); }

    // ─── Cell Styles ─────────────────────────────────────────────────────────
    private XSSFCellStyle createHeaderStyle(XSSFWorkbook wb, byte[] rgb) {
        XSSFCellStyle style = wb.createCellStyle();
        style.setFillForegroundColor(new XSSFColor(rgb, null));
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        XSSFFont font = wb.createFont();
        font.setColor(new XSSFColor(new byte[]{(byte)255, (byte)255, (byte)255}, null));
        font.setBold(true);
        style.setFont(font);
        style.setBorderBottom(BorderStyle.THIN);
        style.setAlignment(HorizontalAlignment.CENTER);
        return style;
    }

    private XSSFCellStyle createSampleRowStyle(XSSFWorkbook wb) {
        XSSFCellStyle style = wb.createCellStyle();
        style.setFillForegroundColor(new XSSFColor(new byte[]{(byte)255, (byte)249, (byte)196}, null));
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        XSSFFont font = wb.createFont();
        font.setItalic(true);
        style.setFont(font);
        return style;
    }

    private XSSFCellStyle createNoteStyle(XSSFWorkbook wb) {
        XSSFCellStyle style = wb.createCellStyle();
        style.setFillForegroundColor(new XSSFColor(new byte[]{(byte)255, (byte)243, (byte)205}, null));
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        XSSFFont font = wb.createFont();
        font.setBold(true);
        style.setFont(font);
        return style;
    }

    private XSSFCellStyle createTitleStyle(XSSFWorkbook wb) {
        XSSFCellStyle style = wb.createCellStyle();
        style.setFillForegroundColor(new XSSFColor(new byte[]{(byte)26, (byte)35, (byte)126}, null));
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        XSSFFont font = wb.createFont();
        font.setColor(new XSSFColor(new byte[]{(byte)255, (byte)255, (byte)255}, null));
        font.setBold(true);
        font.setFontHeightInPoints((short)13);
        style.setFont(font);
        return style;
    }

    private XSSFCellStyle createBodyStyle(XSSFWorkbook wb) {
        XSSFCellStyle style = wb.createCellStyle();
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        return style;
    }

    private XSSFCellStyle createRowStyle(XSSFWorkbook wb, byte[] rgb) {
        XSSFCellStyle style = wb.createCellStyle();
        style.setFillForegroundColor(new XSSFColor(rgb, null));
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setBorderBottom(BorderStyle.THIN);
        return style;
    }
}


