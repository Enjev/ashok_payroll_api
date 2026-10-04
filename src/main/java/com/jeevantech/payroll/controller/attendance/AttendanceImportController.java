package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.tams.BulkImportResult;
import com.jeevantech.payroll.service.attendance.AttendanceImportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@RestController
@RequestMapping("/api/v1/attendance/import")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Attendance Import", description = "Bulk import attendance punch records from TXT/CSV/Excel files")
public class AttendanceImportController {

    /** Spreadsheet / text imports: 10 MB (documents and images are limited to 5 MB elsewhere). */
    private static final long MAX_IMPORT_BYTES = 10L * 1024 * 1024;

    private final AttendanceImportService attendanceImportService;

    @PostMapping(consumes = "multipart/form-data")
    @PreAuthorize("hasAuthority('ATTENDANCE:IMPORT')")
    @Operation(summary = "Import attendance from file",
            description = "Upload a TXT/CSV or Excel file to bulk import attendance punch records. " +
                    "Format: empNo, punchDateTime, punchDirection, branchId, location. " +
                    "Returns import summary with success/error counts.")
    public ResponseEntity<ApiResponse<BulkImportResult>> importAttendance(
            @RequestParam("file") MultipartFile file) {

        if (file.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error("File is empty. Please upload a non-empty TXT, CSV, or Excel file."));
        }

        String filename = file.getOriginalFilename();
        String lowerName = filename == null ? "" : filename.toLowerCase(java.util.Locale.ROOT);
        if (lowerName.endsWith(".xls")) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                    "The old Excel format (.xls) is not supported. Please save the file as .xlsx, or use .csv or .txt.");
        }
        if (!lowerName.endsWith(".txt") && !lowerName.endsWith(".csv") && !lowerName.endsWith(".xlsx")) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                    "Unsupported file format. Please upload a .txt, .csv or .xlsx file.");
        }
        if (file.getSize() > MAX_IMPORT_BYTES) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                    "File exceeds the maximum allowed size of 10 MB.");
        }

        BulkImportResult result = attendanceImportService.importAttendance(file);
        log.info("Import result: total={}, success={}, errors={}, reprocessed={}",
                result.getTotalRows(), result.getSuccessCount(), result.getErrorCount(), result.getReprocessedCount());

        if (result.getErrorCount() > 0 && result.getSuccessCount() == 0) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Import failed with errors", result));
        }

        return ResponseEntity.ok(ApiResponse.success("Import completed", result));
    }

    @GetMapping("/template")
    @PreAuthorize("hasAuthority('ATTENDANCE:IMPORT')")
    @Operation(summary = "Download attendance import template",
            description = "Download a CSV template for importing attendance punches.")
    public ResponseEntity<byte[]> downloadTemplate() {
        String template = "empNo,punchDateTime,punchDirection,branchId,location\n" +
                "EMP001,2026-06-01 09:00:00,IN,1,Main Gate\n" +
                "EMP001,2026-06-01 18:00:00,OUT,1,Main Gate\n";
        byte[] data = template.getBytes(java.nio.charset.StandardCharsets.UTF_8);

        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.setContentType(org.springframework.http.MediaType.parseMediaType("text/csv"));
        headers.setContentDispositionFormData("attachment", "attendance_import_template.csv");

        return ResponseEntity.ok()
                .headers(headers)
                .body(data);
    }
}
