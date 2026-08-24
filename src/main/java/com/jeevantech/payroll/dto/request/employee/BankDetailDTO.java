package com.jeevantech.payroll.dto.request.employee;

import com.jeevantech.payroll.validation.ValidationGroups;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Bank detail DTO for an employee.
 *
 * <p>Validation rules:
 * <ul>
 *   <li>Required fields ({@code branchId}, {@code nameInBank}, {@code acNo}, {@code status},
 *       {@code isPrimary}) are enforced only on {@link ValidationGroups.FullSave}.</li>
 *   <li>Format constraints ({@code @Size}, {@code @Pattern}) apply on both groups so that
 *       any value provided on a draft save is still structurally valid.</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BankDetailDTO {

    /** Required bank registry FK for a complete employee record. */
    @NotNull(groups = ValidationGroups.FullSave.class, message = "Branch ID is required")
    private Integer branchId;

    @NotBlank(groups = ValidationGroups.FullSave.class, message = "Name in bank is required")
    private String nameInBank;

    @NotBlank(groups = ValidationGroups.FullSave.class, message = "Account number is required")
    @Size(
        min = 9, max = 18,
        groups = {ValidationGroups.DraftSave.class, ValidationGroups.FullSave.class},
        message = "Account number must be between 9 and 18 digits"
    )
    @Pattern(
        regexp = "^[0-9]+$",
        groups = {ValidationGroups.DraftSave.class, ValidationGroups.FullSave.class},
        message = "Account number must contain only digits"
    )
    private String acNo;

    @NotBlank(groups = ValidationGroups.FullSave.class, message = "Status is required")
    @Pattern(
        regexp = "Operative|In-operative",
        groups = {ValidationGroups.DraftSave.class, ValidationGroups.FullSave.class},
        message = "Status must be 'Operative' or 'In-operative'"
    )
    private String status;

    @NotBlank(groups = ValidationGroups.FullSave.class, message = "Branch name is required")
    private String branchName;

    private Integer bankId;   // Payload field
    private String bankName;  // Payload field

    @NotBlank(groups = ValidationGroups.FullSave.class, message = "IFSC code is required")
    @Pattern(
        regexp = "^[A-Z]{4}0[A-Z0-9]{6}$",
        groups = {ValidationGroups.DraftSave.class, ValidationGroups.FullSave.class},
        message = "IFSC code must be valid format (e.g., SBIN0001234)"
    )
    private String ifscCode;

    private String accountType; // Savings, Current

    @NotNull(groups = ValidationGroups.FullSave.class, message = "Primary account flag is required")
    private Boolean isPrimary;

    private String passbookImage; // GCS URL
}
