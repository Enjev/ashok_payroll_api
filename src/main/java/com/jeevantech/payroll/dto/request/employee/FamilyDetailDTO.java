package com.jeevantech.payroll.dto.request.employee;

import com.jeevantech.payroll.validation.ValidationGroups;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Family detail DTO for an employee.
 *
 * <p>Validation rules:
 * <ul>
 *   <li>{@code relationName} and {@code relationTypeId} are required only on
 *       {@link ValidationGroups.FullSave}.</li>
 *   <li>Heirship range checks apply on both groups — they are harmless on null values
 *       because Bean Validation skips numeric constraints when the value is null.</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FamilyDetailDTO {

    private Integer familyDetailId;

    @NotBlank(groups = ValidationGroups.FullSave.class, message = "Relation name is required")
    private String relationName;

    @NotNull(groups = ValidationGroups.FullSave.class, message = "Relation type is required")
    private Integer relationTypeId;

    private LocalDate dob;
    private Boolean heirshipStatus;

    @DecimalMin(value = "0.0", message = "Heirship percentage must be between 0 and 100")
    @DecimalMax(value = "100.0", message = "Heirship percentage must be between 0 and 100")
    private BigDecimal heirshipPct;

    private String occupation;
    private String mobileNo;
    private String uhIdNo;
    private String relationType;
    private String uhIdNo;
}
