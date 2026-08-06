package com.jeevantech.payroll.dto.request.employee;

import com.jeevantech.payroll.validation.ValidationGroups;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * KYC detail DTO for an employee.
 *
 * <p>Validation rules:
 * <ul>
 *   <li>{@code kycTypeId}, {@code nameInKyc}, and {@code kycNo} are required only on
 *       {@link ValidationGroups.FullSave}.</li>
 *   <li>All other fields are optional on both save modes.</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KycDetailDTO {

    private Integer kycDetailId; // ID for existing records

    @NotNull(groups = ValidationGroups.FullSave.class, message = "KYC type is required")
    private Integer kycTypeId;

    @NotBlank(groups = ValidationGroups.FullSave.class, message = "Name in KYC is required")
    private String nameInKyc;

    @NotBlank(groups = ValidationGroups.FullSave.class, message = "KYC number is required")
    private String kycNo;

    private LocalDate expiryDate;
    private String attachment;          // GCS URL or base64
    private String attachmentBack;      // GCS URL or base64
    private Integer documentPhotoId;    // Payload field
    private Integer documentPhotoBackId;// Payload field

    private String issuingAuthority;
    private LocalDate issueDate;
    private String kycType;
}
