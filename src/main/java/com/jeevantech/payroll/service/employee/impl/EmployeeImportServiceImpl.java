package com.jeevantech.payroll.service.employee.impl;

import com.jeevantech.payroll.dto.request.employee.EmployeeImportResultDTO;
import com.jeevantech.payroll.dto.request.employee.EmployeeImportRowDTO;
import com.jeevantech.payroll.dto.request.employee.BankDetailDTO;
import com.jeevantech.payroll.dto.request.employee.BenefitDetailDTO;
import com.jeevantech.payroll.dto.request.employee.ContactDetailDTO;
import com.jeevantech.payroll.dto.request.employee.CreateEmployeeRequest;
import com.jeevantech.payroll.dto.request.employee.JobDetailDTO;
import com.jeevantech.payroll.dto.request.employee.KycDetailDTO;
import com.jeevantech.payroll.entity.master.MasterBank;
import com.jeevantech.payroll.entity.master.MasterBankBranch;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.EmployeeNotFoundException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterBankBranchRepository;
import com.jeevantech.payroll.repository.master.MasterBankRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import com.jeevantech.payroll.service.employee.EmployeeImportService;
import com.jeevantech.payroll.service.employee.EmployeeService;
import com.jeevantech.payroll.validation.ValidationGroups;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.ResolverStyle;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;

@Slf4j
@Service
public class EmployeeImportServiceImpl implements EmployeeImportService {

    private static final String EXPIRED_MESSAGE = "Import session expired, please re-upload the file.";

    // Validated rows awaiting confirmation (keyed by token). Bounded and expiring so abandoned
    // uploads cannot pile up in memory; a confirm after expiry asks the user to re-upload.
    private final Cache<String, List<EmployeeImportRowDTO>> pendingImports = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(30))
            .maximumSize(200)
            .build();

    private final EmpMasterRepository empMasterRepository;
    private final EmployeeService employeeService;
    private final MasterCommonLookupRepository lookupRepository;
    private final MasterBranchRepository branchRepository;
    private final MasterSalaryCategoryRepository salaryCategoryRepository;
    private final MasterBankBranchRepository bankBranchRepository;
    private final MasterBankRepository bankRepository;
    private final Validator validator;

    public EmployeeImportServiceImpl(EmpMasterRepository empMasterRepository,
                                     EmployeeService employeeService,
                                     MasterCommonLookupRepository lookupRepository,
                                     MasterBranchRepository branchRepository,
                                     MasterSalaryCategoryRepository salaryCategoryRepository,
                                     MasterBankBranchRepository bankBranchRepository,
                                     MasterBankRepository bankRepository,
                                     Validator validator) {
        this.empMasterRepository = empMasterRepository;
        this.employeeService = employeeService;
        this.lookupRepository = lookupRepository;
        this.branchRepository = branchRepository;
        this.salaryCategoryRepository = salaryCategoryRepository;
        this.bankBranchRepository = bankBranchRepository;
        this.bankRepository = bankRepository;
        this.validator = validator;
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
    private static final Pattern EMP_NO_PATTERN  = Pattern.compile("^[0-9]{4,10}$");
    // STRICT so 31-02-2024 and 99-99-9999 are rejected rather than rolled over
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd-MM-uuuu").withResolverStyle(ResolverStyle.STRICT);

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
        String fileName = file.getOriginalFilename();
        String lowerName = fileName == null ? "" : fileName.trim().toLowerCase(Locale.ROOT);
        if (lowerName.endsWith(".xls")) {
            throw new ValidationException("Old Excel (.xls) files are not supported. Please save the file as .xlsx and upload it again.");
        }
        if (!lowerName.endsWith(".xlsx")) {
            throw new ValidationException("Please upload an Excel (.xlsx) file.");
        }

        MasterIndex masters = loadMasters();
        LocalDate today = LocalDate.now();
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
                    throw new ValidationException("Invalid template: No sheets found in the Excel file.");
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
                boolean existsInDb = false;
                if (isBlank(dto.getEmpNo())) {
                    errors.add("Employee ID is required");
                } else if (!EMP_NO_PATTERN.matcher(dto.getEmpNo()).matches()) {
                    errors.add("Employee ID must be 4 to 10 digits");
                } else if (seenEmpNos.contains(dto.getEmpNo())) {
                    errors.add("Employee ID is duplicated within this sheet");
                } else if (dbExistingEmpNos.contains(dto.getEmpNo())) {
                    existsInDb = true;
                } else {
                    seenEmpNos.add(dto.getEmpNo());
                }

                // ── Section 1: Bio-Data ───────────────────────
                if (isBlank(dto.getFirstName()))         errors.add("First Name is required");
                if (isBlank(dto.getGender()))            errors.add("Gender is required");
                else if (!isOneOf(dto.getGender(), GENDER_OPTIONS)) errors.add("Gender must be Male, Female, or Other");
                if (isBlank(dto.getDateOfBirth()))       errors.add("Date of Birth is required");
                else {
                    LocalDate dob = parseDate(dto.getDateOfBirth());
                    if (dob == null) errors.add("Date of Birth must be a real date in DD-MM-YYYY format");
                    else if (!dob.isBefore(today)) errors.add("Date of Birth must be in the past");
                }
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
                else {
                    LocalDate doj = parseDate(dto.getDateOfJoining());
                    if (doj == null) errors.add("Date of Joining must be a real date in DD-MM-YYYY format");
                    else if (doj.isAfter(today)) errors.add("Date of Joining cannot be a future date");
                }

                // Master names must exist (resolved to ids when the employee is created)
                if (!isBlank(dto.getDepartment()) && masters.lookup("DEPT", dto.getDepartment()) == null)
                    errors.add("Department '" + dto.getDepartment() + "' was not found in the department master");
                if (!isBlank(dto.getDesignation()) && masters.lookup("DESG", dto.getDesignation()) == null)
                    errors.add("Designation '" + dto.getDesignation() + "' was not found in the designation master");
                if (!isBlank(dto.getBranch()) && masters.branch(dto.getBranch()) == null)
                    errors.add("Branch '" + dto.getBranch() + "' was not found in the branch master");
                if (!isBlank(dto.getDivision()) && masters.lookup("DIV", dto.getDivision()) == null)
                    errors.add("Division '" + dto.getDivision() + "' was not found in the division master");
                if (!isBlank(dto.getCategory()) && masters.salaryCategory(dto.getCategory()) == null)
                    errors.add("Salary Category '" + dto.getCategory() + "' was not found in the salary category master");
                if (!isBlank(dto.getAccommodation()) && masters.lookup("ACCOMMODATION", dto.getAccommodation()) == null)
                    errors.add("Accommodation '" + dto.getAccommodation() + "' was not found in the accommodation master");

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

                // An existing employee number is not an error: the row is skipped and reported,
                // while the rest of the file still imports.
                if (existsInDb && errors.isEmpty()) {
                    errors.add("Employee ID already exists — this row will be skipped");
                    dto.setStatus("SKIPPED_EXISTING");
                } else {
                    if (existsInDb) errors.add("Employee ID already exists");
                    dto.setStatus(errors.isEmpty() ? "VALID" : "FAILED");
                }
                dto.setErrors(errors);
                rows.add(dto);
            }
        }

        long valid   = rows.stream().filter(r -> "VALID".equals(r.getStatus())).count();
        long failed  = rows.stream().filter(r -> "FAILED".equals(r.getStatus())).count();
        long skipped = rows.stream().filter(r -> "SKIPPED_EXISTING".equals(r.getStatus())).count();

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
                .skippedRows((int) skipped)
                .confirmationToken(token)
                .rows(rows)
                .message(String.format("Validation complete: %d valid, %d failed, %d already exist (will be skipped) out of %d total rows.",
                        valid, failed, skipped, rows.size()))
                .build();
    }

    // ─── Confirm Import ───────────────────────────────────────────────────────
    // Deliberately NOT @Transactional: EmployeeService.createOrUpdateEmployee opens its own
    // transaction per call, so each row commits (or rolls back) on its own and one bad row
    // cannot undo the others.
    @Override
    public EmployeeImportResultDTO confirmImport(String token) throws IOException {
        // asMap().remove is atomic, so a double-click cannot import the same file twice
        List<EmployeeImportRowDTO> pending = token == null ? null : pendingImports.asMap().remove(token);
        if (pending == null) {
            throw new ValidationException(EXPIRED_MESSAGE);
        }

        MasterIndex masters = loadMasters();
        int created = 0, skipped = 0, failed = 0;

        for (EmployeeImportRowDTO row : pending) {
            List<String> errors = new ArrayList<>();
            try {
                // Re-check at save time: someone may have added this number since validation.
                if (empMasterRepository.existsByEmpNo(row.getEmpNo())) {
                    row.setStatus("SKIPPED_EXISTING");
                    errors.add("Employee ID already exists — row skipped");
                    skipped++;
                } else {
                    CreateEmployeeRequest request = toCreateRequest(row, masters);
                    Set<ConstraintViolation<CreateEmployeeRequest>> violations =
                            validator.validate(request, ValidationGroups.DraftSave.class);
                    if (!violations.isEmpty()) {
                        violations.stream().map(ConstraintViolation::getMessage).sorted().forEach(errors::add);
                        row.setStatus("FAILED");
                        failed++;
                    } else {
                        employeeService.createOrUpdateEmployee(request, false);
                        row.setStatus("CREATED");
                        created++;
                    }
                }
            } catch (DuplicateResourceException | ValidationException | IllegalArgumentException
                     | ResourceNotFoundException | EmployeeNotFoundException e) {
                errors.add(e.getMessage());
                row.setStatus("FAILED");
                failed++;
            } catch (Exception e) {
                String ref = UUID.randomUUID().toString().substring(0, 8);
                log.error("Employee import row {} (emp {}) failed [ref {}]", row.getRowNumber(), row.getEmpNo(), ref, e);
                errors.add("Could not be saved due to a system error. Reference: " + ref);
                row.setStatus("FAILED");
                failed++;
            }
            row.setErrors(errors);
        }

        return EmployeeImportResultDTO.builder()
                .totalRows(pending.size())
                .validRows(created)
                .createdRows(created)
                .skippedRows(skipped)
                .failedRows(failed)
                .rows(pending)
                .message(String.format("Import finished: %d created (as Draft), %d skipped (already exist), %d failed.",
                        created, skipped, failed))
                .build();
    }

    /** Maps a validated sheet row to the same request the Add Employee draft save uses. */
    private CreateEmployeeRequest toCreateRequest(EmployeeImportRowDTO r, MasterIndex masters) {
        CreateEmployeeRequest.CreateEmployeeRequestBuilder b = CreateEmployeeRequest.builder()
                .empNo(r.getEmpNo())
                .firstName(r.getFirstName())
                .middleName(blankToNull(r.getMiddleName()))
                .lastName(blankToNull(r.getLastName()))
                .dob(parseDate(r.getDateOfBirth()))
                .nationality(blankToNull(r.getNationality()))
                .motherTongue(blankToNull(r.getMotherTongue()))
                .bloodGroup(blankToNull(r.getBloodGroup()))
                .isUser(false)
                .isDraft(true)
                .status("DRAFT");

        // Gender / marital status: use the master's own spelling when it matches
        MasterCommonLookup gender = masters.lookup("GENDER", "Other".equalsIgnoreCase(r.getGender()) ? "Prefer not to say" : r.getGender());
        if (gender != null) b.genderId(gender.getLookupId()); else b.gender(r.getGender());
        if (!isBlank(r.getMaritalStatus())) {
            MasterCommonLookup marital = masters.lookup("MARITAL_STATUS", r.getMaritalStatus());
            if (marital != null) b.maritalStatusId(marital.getLookupId()); else b.maritalStatus(r.getMaritalStatus());
        }

        b.contactDetails(List.of(ContactDetailDTO.builder()
                .addressType("CURRENT")
                .isPrimary(true)
                .mobileNo(r.getMobileNo())
                .emailId(blankToNull(r.getEmailId()))
                .addressText(blankToNull(r.getAddressText()))
                .pincode(isBlank(r.getPincode()) ? null : Integer.valueOf(r.getPincode().trim()))
                .build()));

        JobDetailDTO.JobDetailDTOBuilder job = JobDetailDTO.builder().dateOfJoining(parseDate(r.getDateOfJoining()));
        MasterCommonLookup l;
        if ((l = masters.lookup("DEPT", r.getDepartment())) != null) job.departmentId(l.getLookupId());
        if ((l = masters.lookup("DESG", r.getDesignation())) != null) job.designationId(l.getLookupId());
        if ((l = masters.lookup("DIV", r.getDivision())) != null) job.divisionId(l.getLookupId());
        if ((l = masters.lookup("ACCOMMODATION", r.getAccommodation())) != null) job.accommodationId(l.getLookupId());
        MasterBranch branch = masters.branch(r.getBranch());
        if (branch != null) job.branchId(branch.getBranchId());
        MasterSalaryCategory category = masters.salaryCategory(r.getCategory());
        if (category != null) job.salaryCategoryId(category.getId());
        if (!isBlank(r.getWeekOffDay())) {
            // The employee record holds one week-off day; the first one listed is used
            l = masters.lookup("WEEK_OFF", r.getWeekOffDay().split(",")[0].trim());
            if (l != null) job.weekOffDayId(l.getLookupId());
        }
        b.jobDetail(job.build());

        BankDetailDTO.BankDetailDTOBuilder bank = BankDetailDTO.builder()
                .nameInBank(r.getNameInBank())
                .acNo(r.getAccountNumber().replaceAll("\\s+", ""))
                .ifscCode(r.getIfscCode().trim().toUpperCase())
                .branchName(blankToNull(r.getBranchName()))
                .accountType(blankToNull(r.getAccountType()))
                .status("Operative")
                .isPrimary(true);
        Optional<MasterBankBranch> registry = bankBranchRepository.findByIfscCode(r.getIfscCode().trim().toUpperCase());
        if (registry.isPresent()) {
            bank.branchId(registry.get().getBranchId());
        } else if (!isBlank(r.getBankName())) {
            bankRepository.findByBankNameIgnoreCase(r.getBankName().trim()).map(MasterBank::getBankId).ifPresent(bank::bankId);
        }
        b.bankDetails(List.of(bank.build()));

        if (!isBlank(r.getKycNumber())) {
            KycDetailDTO.KycDetailDTOBuilder kyc = KycDetailDTO.builder()
                    .kycNo(r.getKycNumber())
                    .nameInKyc(blankToNull(r.getNameInKyc()));
            l = masters.lookup("KYC_TYPE", kycMasterName(r.getKycType()));
            if (l != null) kyc.kycTypeId(l.getLookupId());
            b.kycDetails(List.of(kyc.build()));
        }

        b.benefitDetail(BenefitDetailDTO.builder()
                .isPf("Yes".equalsIgnoreCase(r.getIsPf()))
                .isEsi("Yes".equalsIgnoreCase(r.getIsEsi()))
                .pfNo(blankToNull(r.getPfNo()))
                .esiNo(blankToNull(r.getEsiNo()))
                .uanNo(blankToNull(r.getUanNo()))
                .uhIdNo(blankToNull(r.getUhIdNo()))
                .build());

        return b.build();
    }

    /** The template's KYC dropdown spells a few types differently from the master. */
    private String kycMasterName(String templateName) {
        if (templateName == null) return null;
        return switch (templateName.trim().toLowerCase(Locale.ROOT)) {
            case "pan" -> "PAN Card";
            case "voter id" -> "Voter Id";
            case "driving licence" -> "Driving License";
            default -> templateName.trim();
        };
    }

    private String blankToNull(String s) { return isBlank(s) ? null : s.trim(); }

    /** Strict DD-MM-YYYY parse; null when it is not a real calendar date (e.g. 99-99-9999, 31-02-2024). */
    private LocalDate parseDate(String value) {
        if (value == null || !DATE_PATTERN.matcher(value.trim()).matches()) return null;
        try {
            return LocalDate.parse(value.trim(), DATE_FORMAT);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    // ─── Master lookups (case-insensitive by name) ────────────────────────────
    private MasterIndex loadMasters() {
        MasterIndex idx = new MasterIndex();
        for (String category : List.of("DEPT", "DESG", "DIV", "ACCOMMODATION", "WEEK_OFF", "KYC_TYPE", "GENDER", "MARITAL_STATUS")) {
            Map<String, MasterCommonLookup> byName = new HashMap<>();
            for (MasterCommonLookup m : lookupRepository.findByCategoryCodeAndIsActive(category, true)) {
                if (m.getLookupValue() != null) byName.putIfAbsent(m.getLookupValue().trim().toLowerCase(Locale.ROOT), m);
            }
            idx.lookups.put(category, byName);
        }
        for (MasterBranch br : branchRepository.findByIsActiveTrue()) {
            if (br.getBranchName() != null) idx.branches.putIfAbsent(br.getBranchName().trim().toLowerCase(Locale.ROOT), br);
        }
        for (MasterSalaryCategory c : salaryCategoryRepository.findAll()) {
            if (c.getCategoryName() != null) idx.categories.putIfAbsent(c.getCategoryName().trim().toLowerCase(Locale.ROOT), c);
        }
        return idx;
    }

    private static final class MasterIndex {
        final Map<String, Map<String, MasterCommonLookup>> lookups = new HashMap<>();
        final Map<String, MasterBranch> branches = new HashMap<>();
        final Map<String, MasterSalaryCategory> categories = new HashMap<>();

        MasterCommonLookup lookup(String category, String name) {
            if (name == null || name.isBlank()) return null;
            return lookups.getOrDefault(category, Map.of()).get(name.trim().toLowerCase(Locale.ROOT));
        }
        MasterBranch branch(String name) {
            return name == null || name.isBlank() ? null : branches.get(name.trim().toLowerCase(Locale.ROOT));
        }
        MasterSalaryCategory salaryCategory(String name) {
            return name == null || name.isBlank() ? null : categories.get(name.trim().toLowerCase(Locale.ROOT));
        }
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
                boolean skippedRow = "SKIPPED_EXISTING".equals(row.getStatus());
                errCell.setCellValue(valid ? "✅ OK" : (skippedRow ? "⚠ " : "❌ ") + String.join("; ", row.getErrors()));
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


