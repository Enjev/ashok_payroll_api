package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.response.tams.BulkImportResult;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendRawPunch;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendRawPunchRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.DateTimeFormatterBuilder;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceImportService {

    private final EmpMasterRepository empMasterRepository;
    private final MasterBranchRepository branchRepository;
    private final EmpAttendRawPunchRepository punchRepository;
    private final EmpAttendDailySummaryRepository dailySummaryRepository;
    private final AttendanceService attendanceService;

    private static final DateTimeFormatter DATE_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter TIME_FMT_SEC = DateTimeFormatter.ofPattern("HH:mm:ss");

    @Transactional
    public BulkImportResult importAttendance(MultipartFile file) {
        String filename = file.getOriginalFilename();
        if (filename == null) filename = "unknown";

        BulkImportResult result = BulkImportResult.builder().build();
        Set<String> reprocessKeys = new LinkedHashSet<>();

        try {
            if (filename.toLowerCase(java.util.Locale.ROOT).endsWith(".xlsx")) {
                parseExcel(file.getInputStream(), result, reprocessKeys);
            } else {
                parseText(file.getInputStream(), result, reprocessKeys);
            }
        } catch (Exception e) {
            log.error("Failed to parse import file: {}", e.getMessage());
            result.addError("Failed to parse file: " + e.getMessage());
            return result;
        }

        if (result.getSuccessCount() > 0) {
            // Flush before reprocessing so daily summaries see the new punches
            punchRepository.flush();
            dailySummaryRepository.flush();
            int reprocessed = reprocessDailySummaries(reprocessKeys);
            result.setReprocessedCount(reprocessed);
        }

        log.info("Import completed: {} success, {} errors out of {} rows",
                result.getSuccessCount(), result.getErrorCount(), result.getTotalRows());

        return result;
    }

    private void parseText(InputStream inputStream, BulkImportResult result, Set<String> reprocessKeys) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            String firstLine = reader.readLine();
            if (firstLine == null) return;

            String delimiter = detectDelimiter(firstLine);
            boolean hasHeader = isHeaderLine(firstLine);

            List<String> lines = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (!line.isEmpty()) lines.add(line);
            }

            if (hasHeader) {
                result.setTotalRows(lines.size());
                parsePunchCsv(lines, delimiter, result, reprocessKeys);
            } else {
                result.setTotalRows(1 + lines.size());
                List<String> allLines = new ArrayList<>();
                allLines.add(firstLine);
                allLines.addAll(lines);
                parsePunchCsv(allLines, delimiter, result, reprocessKeys);
            }
        }
    }

    private void parseExcel(InputStream inputStream, BulkImportResult result, Set<String> reprocessKeys) throws IOException {
        try (Workbook workbook = new XSSFWorkbook(inputStream)) {
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet.getPhysicalNumberOfRows() == 0) return;

            Row headerRow = sheet.getRow(0);
            if (headerRow == null) return;

            int lastRowNum = sheet.getLastRowNum();
            result.setTotalRows(lastRowNum);

            for (int i = 1; i <= lastRowNum; i++) {
                Row row = sheet.getRow(i);
                if (row == null) continue;
                try {
                    processPunchRow(
                            getCellValue(row, 0), getCellValue(row, 1),
                            getCellValue(row, 2), getCellValue(row, 3),
                            getCellValue(row, 4), result, reprocessKeys
                    );
                } catch (Exception e) {
                    result.addError("Row " + (i + 1) + ": " + e.getMessage());
                }
            }
        }
    }

    private String detectDelimiter(String line) {
        if (line.contains("\t")) return "\t";
        if (line.contains("|")) return "\\|";
        return ",";
    }

    private boolean isHeaderLine(String line) {
        String lower = line.toLowerCase();
        return lower.contains("empno") || lower.contains("emp_no") || lower.contains("employee") || lower.contains("emp");
    }

    private String getCellValue(Row row, int idx) {
        Cell cell = row.getCell(idx);
        if (cell == null) return "";
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue().trim();
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    yield cell.getLocalDateTimeCellValue().toString().replace("T", " ");
                }
                double val = cell.getNumericCellValue();
                if (val == Math.floor(val) && !Double.isInfinite(val)) {
                    yield String.valueOf((long) val);
                }
                yield String.valueOf(val);
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            default -> "";
        };
    }

    private void parsePunchCsv(List<String> dataLines, String delimiter, BulkImportResult result, Set<String> reprocessKeys) {
        for (int i = 0; i < dataLines.size(); i++) {
            try {
                String[] parts = dataLines.get(i).split(delimiter);
                if (parts.length < 3) {
                    result.addError("Row " + (i + 1) + ": Insufficient columns (need empNo, punchDateTime, punchDirection)");
                    continue;
                }
                processPunchRow(parts[0].trim(), parts[1].trim(), parts[2].trim().toUpperCase(),
                        parts.length > 3 ? parts[3].trim() : "",
                        parts.length > 4 ? parts[4].trim() : "",
                        result, reprocessKeys);
            } catch (Exception e) {
                result.addError("Row " + (i + 1) + ": " + e.getMessage());
            }
        }
    }

    private void processPunchRow(String empNo, String punchDateTime, String direction, String branchIdStr, String location, BulkImportResult result, Set<String> reprocessKeys) {
        EmpMaster employee = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new IllegalArgumentException("Employee not found: " + empNo));

        if (!direction.equals("IN") && !direction.equals("OUT")) {
            throw new com.jeevantech.payroll.exception.ValidationException("Invalid punch direction '" + direction + "' for " + empNo + ". Must be IN or OUT.");
        }

        LocalDateTime pTime = parseDateTime(punchDateTime, empNo);

        Integer branchId = parseBranchId(branchIdStr);
        MasterBranch branch = resolveBranch(branchId, employee);

        EmpAttendDailySummary summary = dailySummaryRepository
                .findByEmployeeEmpNoAndAttendDate(empNo, pTime.toLocalDate())
                .orElseGet(() -> dailySummaryRepository.save(
                        EmpAttendDailySummary.builder()
                                .employee(employee)
                                .branch(branch)
                                .attendDate(pTime.toLocalDate())
                                .build()
                ));

        punchRepository.save(EmpAttendRawPunch.builder()
                .employee(employee)
                .branch(branch)
                .punchTime(pTime)
                .punchDirection(direction)
                .punchLocation(location.isEmpty() ? "Import" : location)
                .dailySummary(summary)
                .build());

        reprocessKeys.add(empNo + "|" + pTime.toLocalDate());
        result.setSuccessCount(result.getSuccessCount() + 1);
    }


    private MasterBranch resolveBranch(Integer branchId, EmpMaster employee) {
        if (branchId != null) {
            MasterBranch branch = branchRepository.findById(branchId).orElse(null);
            if (branch != null) return branch;
        }
        if (employee.getJobDetail() != null && employee.getJobDetail().getBranch() != null) {
            return employee.getJobDetail().getBranch();
        }
        throw new com.jeevantech.payroll.exception.ValidationException("No valid branch found for employee " + employee.getEmpNo() + " and no branch ID provided in import.");
    }

    private int reprocessDailySummaries(Set<String> reprocessKeys) {
        int count = 0;
        for (String key : reprocessKeys) {
            String[] parts = key.split("\\|");
            String empNo = parts[0];
            LocalDate date = LocalDate.parse(parts[1], DATE_FMT);
            try {
                attendanceService.refreshDailyAttendance(empNo, date);
                count++;
            } catch (Exception e) {
                log.warn("Failed to reprocess summary for {} on {}: {}", empNo, date, e.getMessage());
            }
        }
        return count;
    }

    private LocalDateTime parseDateTime(String value, String empNo) {
        String[] patterns = {
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "dd-MMM-yyyy HH:mm:ss",
            "dd-MMM-yyyy HH:mm",
            "dd-MMM-yy HH:mm:ss",
            "dd-MMM-yy HH:mm",
            "d-MMM-yy HH:mm:ss",
            "d-MMM-yy HH:mm",
            "M/d/yyyy H:mm:ss",
            "M/d/yyyy H:mm",
            "MM/dd/yyyy HH:mm:ss",
            "MM/dd/yyyy HH:mm",
            "dd/MM/yyyy HH:mm:ss",
            "dd/MM/yyyy HH:mm"
        };
        for (String pattern : patterns) {
            try {
                DateTimeFormatter formatter = new DateTimeFormatterBuilder()
                        .parseCaseInsensitive()
                        .appendPattern(pattern)
                        .toFormatter(Locale.ENGLISH);
                return LocalDateTime.parse(value.trim(), formatter);
            } catch (DateTimeParseException ignored) {
            }
        }
        try {
            return LocalDateTime.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new com.jeevantech.payroll.exception.ValidationException("Invalid date/time '" + value + "' for " + empNo + ". Supported formats include yyyy-MM-dd HH:mm, dd-MMM-yy HH:mm, M/d/yyyy H:mm, etc.");
        }
    }

    private LocalTime parseTime(String value) {
        try {
            return LocalTime.parse(value, TIME_FMT);
        } catch (DateTimeParseException e1) {
            try {
                return LocalTime.parse(value, TIME_FMT_SEC);
            } catch (DateTimeParseException e2) {
                throw new com.jeevantech.payroll.exception.ValidationException("Invalid time format '" + value + "'. Expected HH:mm or HH:mm:ss");
            }
        }
    }

    private Integer parseBranchId(String branchIdStr) {
        if (branchIdStr == null || branchIdStr.trim().isEmpty()) return null;
        try {
            return Integer.parseInt(branchIdStr.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
