package com.jeevantech.payroll.validation;

import jakarta.validation.groups.Default;

/**
 * Spring Validation Groups for the Employee domain.
 *
 * <p>Two mutually exclusive save modes are supported:
 * <ul>
 *   <li>{@link DraftSave} – relaxed rules; only business-logic constraints
 *       (range checks, format checks) apply. Required-field constraints are
 *       skipped so incomplete records can be persisted as DRAFT.</li>
 *   <li>{@link FullSave} – all constraints active; used for CREATE and UPDATE
 *       when the employee record must be complete enough to be ACTIVE.</li>
 * </ul>
 *
 * <h3>Usage in DTOs</h3>
 * <pre>{@code
 * // Required only on full save:
 * @NotBlank(groups = ValidationGroups.FullSave.class, message = "Mobile number is required")
 * private String mobileNo;
 *
 * // Format check applies to both draft and full save:
 * @Pattern(regexp = "^[6-9][0-9]{9}$",
 *          groups = {ValidationGroups.DraftSave.class, ValidationGroups.FullSave.class},
 *          message = "Mobile number must be 10 digits starting with 6-9")
 * private String mobileNo;
 * }</pre>
 *
 * <h3>Usage in Controller</h3>
 * <pre>{@code
 * // Draft endpoint (POST with isDraft=true handled in service):
 * @PostMapping("/draft")
 * public ResponseEntity<?> saveDraft(
 *         @Validated(ValidationGroups.DraftSave.class) @RequestBody CreateEmployeeRequest req) { ... }
 *
 * // Full create/update endpoint:
 * @PostMapping
 * public ResponseEntity<?> createEmployee(
 *         @Validated(ValidationGroups.FullSave.class) @RequestBody CreateEmployeeRequest req) { ... }
 * }</pre>
 */
public final class ValidationGroups {

    private ValidationGroups() {
        // utility class
    }

    /**
     * Validation group for draft / partial saves.
     * Only format/range constraints are enforced; @NotNull / @NotBlank
     * constraints are NOT applied unless they are also in this group.
     */
    public interface DraftSave extends Default {}

    /**
     * Validation group for full (active) saves.
     * All constraints — required-field AND format/range — are enforced.
     * Use this for the standard CREATE and UPDATE endpoints.
     */
    public interface FullSave extends Default {}
}
