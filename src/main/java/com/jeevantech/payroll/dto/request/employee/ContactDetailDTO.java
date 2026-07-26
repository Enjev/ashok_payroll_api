package com.jeevantech.payroll.dto.request.employee;

import com.jeevantech.payroll.validation.ValidationGroups;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Contact detail DTO for an employee.
 *
 * <p>Validation rules:
 * <ul>
 *   <li>Mobile / email are required only on {@link ValidationGroups.FullSave}.</li>
 *   <li>Format constraints (pattern, email) apply to both {@link ValidationGroups.DraftSave}
 *       and {@link ValidationGroups.FullSave} — so if a value IS provided on a draft save
 *       it must still be well-formed.</li>
 *   <li>Pincode range check always applies when the field is non-null (Bean Validation
 *       skips {@code @Min}/{@code @Max} for null values automatically).</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContactDetailDTO {

    private String addressType; // PERMANENT, CURRENT

    @Builder.Default
    private Boolean isPrimary = false;

    /** Required for a complete (active) employee record. */
    @NotBlank(groups = ValidationGroups.FullSave.class, message = "Mobile number is required")
    /** Format check also applied on draft saves so partial data is still well-formed. */
    @Pattern(
        regexp = "^[6-9][0-9]{9}$",
        groups = {ValidationGroups.DraftSave.class, ValidationGroups.FullSave.class},
        message = "Mobile number must be 10 digits starting with 6-9"
    )
    private String mobileNo;

    private String resMobileNo;

    /** Required for a complete (active) employee record. */
    @NotBlank(groups = ValidationGroups.FullSave.class, message = "Email is required")
    @Email(
        groups = {ValidationGroups.DraftSave.class, ValidationGroups.FullSave.class},
        message = "Email should be valid"
    )
    private String emailId;

    private String resEmailId;

    private String addressText;

    private Integer geoId;           // Current State
    private Integer countryGeoId;    // Country from Form 7
    private Integer districtGeoId;   // District from Form 7

    @Min(value = 100000, message = "Pincode must be 6 digits")
    @Max(value = 999999, message = "Pincode must be 6 digits")
    private Integer pincode;

    /**
     * Returns the address text for this contact detail.
     */
    public String getAddress() {
        return addressText;
    }
}
