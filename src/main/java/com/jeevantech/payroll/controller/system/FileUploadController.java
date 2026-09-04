package com.jeevantech.payroll.controller.system;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.storage.FileStorageService;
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
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "File Upload", description = "Upload and manage files (employee photos, KYC docs, etc.)")
public class FileUploadController {

    private final FileStorageService fileStorageService;

    @PostMapping("/upload")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:CREATE', 'EMPLOYEE:UPDATE')")
    @Operation(summary = "Upload a file", description = "Upload employee photo, ID proof, or other document. Returns the public URL.")
    public ResponseEntity<ApiResponse<Map<String, String>>> uploadFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam("type") String type) {

        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("File is empty"));
        }

        String contentType = file.getContentType();
        if (contentType == null || (!contentType.equals("image/jpeg") && 
            !contentType.equals("image/jpg") && 
            !contentType.equals("image/png") && 
            !contentType.equals("image/webp") && 
            !contentType.equals("application/pdf"))) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Invalid file type. Only JPEG, PNG, WEBP, and PDF are allowed."));
        }

        String originalName = file.getOriginalFilename();
        if (originalName == null || (!originalName.toLowerCase().endsWith(".jpg") && 
            !originalName.toLowerCase().endsWith(".jpeg") && 
            !originalName.toLowerCase().endsWith(".png") && 
            !originalName.toLowerCase().endsWith(".webp") && 
            !originalName.toLowerCase().endsWith(".pdf"))) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Invalid file extension."));
        }

        String folder;
        switch (type) {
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
                return ResponseEntity.badRequest().body(ApiResponse.error("Unsupported upload type: " + type));
            }
        }

        String objectKey = fileStorageService.uploadFile(file, folder);
        log.info("File uploaded type={}, size={}, key={}", type, file.getSize(), objectKey);
        return ResponseEntity.ok(ApiResponse.success(Map.of("key", objectKey)));
    }

    @PostMapping("/refresh-url")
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
