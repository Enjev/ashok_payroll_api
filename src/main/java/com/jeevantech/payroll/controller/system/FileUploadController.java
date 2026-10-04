package com.jeevantech.payroll.controller.system;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.storage.FileStorageService;
import com.jeevantech.payroll.service.storage.FileValidationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "File Upload", description = "Upload and manage files (employee photos, KYC docs, etc.)")
public class FileUploadController {

    private final FileStorageService fileStorageService;
    private final FileValidationService fileValidationService;

    @PostMapping({"/files/upload", "/uploadFile"})
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Upload a file", description = "Upload employee photo, ID proof, or other document. Returns the public URL.")
    public ResponseEntity<ApiResponse<Map<String, String>>> uploadFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "type", required = false) String type,
            @RequestParam(value = "fileType", required = false) String fileType) {

        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("File is empty"));
        }

        String effectiveType = (type != null && !type.isBlank()) ? type : fileType;
        if (effectiveType == null || effectiveType.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("File type is required"));
        }

        fileValidationService.validate(file, FileValidationService.Profile.IMAGE_OR_PDF);

        String folder;
        switch (effectiveType) {
            case "employee" -> folder = "employee-photos";
            case "idProof" -> folder = "id-proofs";
            case "bank" -> folder = "bank-proofs";
            case "resignation" -> folder = "resignations";
            // Statutory benefit filings issued by the government portals (PDF), kept on
            // file so the personal-file report can splice them in rather than regenerate them.
            case "epfForm2" -> folder = "benefit-docs/epf-form2";
            case "esicPehchan" -> folder = "benefit-docs/esic-pehchan";
            case "performance" -> folder = "performance-proofs";
            case "documents" -> folder = "documents";
            default -> {
                return ResponseEntity.badRequest().body(ApiResponse.error("Unsupported upload type: " + effectiveType));
            }
        }

        String objectKey = fileStorageService.uploadFile(file, folder);
        log.info("File uploaded type={}, size={}, key={}", effectiveType, file.getSize(), objectKey);
        return ResponseEntity.ok(ApiResponse.success(Map.of("key", objectKey, "url", objectKey)));
    }

    @PostMapping("/files/refresh-url")
    // Any authenticated caller, deliberately not a narrower authority: every screen that
    // shows a stored image or document may need to re-sign it, including an employee
    // viewing their own record. What matters is that it is no longer anonymous — this
    // endpoint hands back a working download link for whatever key it is given.
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Refresh a presigned asset URL",
            description = "Given an object key or a previously issued URL (including one that has expired), " +
                    "returns a fresh presigned URL. Call this from the UI when an idle session causes a " +
                    "previously loaded image/document link to stop working.")
    public ResponseEntity<ApiResponse<Map<String, String>>> refreshUrl(@RequestBody Map<String, String> payload) {
        String value = payload.get("value");
        if (value == null || value.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("value is required"));
        }

        String freshUrl = fileStorageService.toPresignedUrl(value);
        return ResponseEntity.ok(ApiResponse.success(Map.of("url", freshUrl)));
    }
}
