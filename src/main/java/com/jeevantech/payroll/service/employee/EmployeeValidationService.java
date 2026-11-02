package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.ContactDetailDTO;
import com.jeevantech.payroll.dto.request.employee.CreateEmployeeRequest;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpContactDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Dedicated service for all employee business-rule validations.
 *
 * <h2>Business Rules</h2>
 *
 * <h3>Rule 1 – Duplicate Contact Details</h3>
 * <ul>
 *   <li>On <strong>create</strong>: no other employee in the system may share
 *       the same email address or mobile number.</li>
 *   <li>On <strong>update</strong>: no <em>other</em> employee (i.e. a different
 *       {@code empNo}) may share the same email address or mobile number.
 *       The employee being updated is allowed to keep its own values.</li>
 *   <li>Blank / null contact values are skipped (they are allowed during draft saves).</li>
 * </ul>
 *
 * <h3>Rule 2 – Status Transition</h3>
 * <ul>
 *   <li>An employee whose current status is {@code ACTIVE} or {@code APPROVED} may
 *       <strong>not</strong> be moved back to {@code PENDING} or {@code APPROVAL PENDING}.
 *       All other transitions are permitted.</li>
 *   <li>Promoting a {@code DRAFT} to {@code ACTIVE} / {@code APPROVED} is allowed here
 *       because the controller's {@code @Validated(FullSave.class)} already guarantees
 *       all required fields were present before this service is invoked.</li>
 * </ul>
 *
 * <h2>Design Notes</h2>
 * <p>Field-format validations (regex, size, @NotNull) are handled declaratively via
 * Spring Validation Groups in {@code EmployeeController} and the DTO annotations.
 * This class contains only <em>business-rule</em> validations that require database
 * lookups or cross-field state checks which cannot be expressed as simple annotations.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmployeeValidationService {

    private final EmpContactDetailRepository contactDetailRepository;
    private final EmpMasterRepository empMasterRepository;

    // =========================================================================
    // Public API
    // =========================================================================

    /**
     * Validate all business rules for an employee create or update request.
     *
     * @param request  the incoming request
     * @param isUpdate {@code true} when updating an existing employee,
     *                 {@code false} when creating a new one
     * @throws DuplicateResourceException if the email or mobile duplicates another employee,
     *                                    or an employee with the same name + DOB already exists
     */
    public void validate(CreateEmployeeRequest request, boolean isUpdate) {
        validateUniqueContactDetails(request, isUpdate);
        validateUniqueNameAndDob(request, isUpdate);
        validateFamilyPhotoRequirement(request);
    }

    /**
     * Validate that if a family photo is uploaded, at least one family member is present.
     */
    void validateFamilyPhotoRequirement(CreateEmployeeRequest request) {
        if (!isBlank(request.getFamilyPhoto())) {
            if (request.getFamilyDetails() == null || request.getFamilyDetails().isEmpty()) {
                throw new ValidationException("At least one family member is required if a family group photo is uploaded.");
            }
        }
    }

    /**
     * Validate that an allowed status transition is being requested.
     *
     * <p>Called separately from {@link #validate(CreateEmployeeRequest, boolean)} because
     * the current status is only available after the employee entity has been loaded from
     * the database.
     *
     * @param currentStatus the status currently stored in the database (may be {@code null}
     *                      for new employees)
     * @param requestedStatus the status value from the incoming request
     * @throws ValidationException if the transition is not permitted
     */
    public void validateStatusTransition(String currentStatus, String requestedStatus) {
        if (currentStatus == null || requestedStatus == null) {
            return; // Nothing to transition from / to
        }

        if (isActiveOrApproved(currentStatus) && isPendingStatus(requestedStatus)) {
            throw new ValidationException(
                    "Cannot change employee status from '" + currentStatus + "' to '" + requestedStatus + "'. " +
                    "An active or approved employee cannot be moved back to a pending state."
            );
        }

        log.debug("Status transition allowed: '{}' → '{}'", currentStatus, requestedStatus);
    }

    // =========================================================================
    // Duplicate-contact validation
    // =========================================================================

    /**
     * Collect all contact DTOs from the request (both single and list fields)
     * and check each email/mobile for uniqueness.
     *
     * <p>Business Rule: an email or mobile that is already associated with a
     * <em>different</em> employee must be rejected.  Blank values are skipped
     * (blank contact fields are allowed for draft saves).
     */
    void validateUniqueContactDetails(CreateEmployeeRequest request, boolean isUpdate) {
        String empNo = resolveEmpNo(request);
        List<ContactDetailDTO> contacts = collectContactDetails(request);

        for (ContactDetailDTO contact : contacts) {
            validateUniqueEmail(contact.getEmailId(), empNo, isUpdate);
            validateUniqueMobile(contact.getMobileNo(), empNo, isUpdate);
        }
    }



    /**
     * Validate that no existing employee has the same first name + middle name + last name + date of birth.
     *
     * <p>Business Rule: An employee with identical name parts and DOB is considered a duplicate.
     * Null vs non-null middle name are treated as distinct values — "John null Doe" and "John Peter Doe"
     * are different people. A different middle name, last name, or first name allows the record.
     */
    void validateUniqueNameAndDob(CreateEmployeeRequest request, boolean isUpdate) {
        String firstName = request.getFirstName();
        String lastName = request.getLastName();
        LocalDate dob = request.getDob();

        // firstName and dob are required for full saves; skip if missing (draft may not have them)
        if (isBlank(firstName) || lastName == null || dob == null) {
            return;
        }

        String excludeEmpNo = isUpdate ? resolveEmpNo(request) : null;
        String middleName = request.getMiddleName();

        boolean isDuplicate = empMasterRepository.existsByNameAndDob(firstName, middleName, lastName, dob, excludeEmpNo);

        if (isDuplicate) {
            String name = (firstName + " " + (middleName != null ? middleName + " " : "") + lastName).trim();
            log.warn("Duplicate name+DOB detected: {} / {}", name, dob);
            throw new DuplicateResourceException("Employee with name '" + name + "' and same date of birth already exists.");
        }
    }

    /**
     * Check that the given email address is not already in use by another employee.
     *
     * @param email    the email to check (skipped if blank)
     * @param empNo    employee number of the record being saved (used in update checks)
     * @param isUpdate {@code true} for update operations
     */
    void validateUniqueEmail(String email, String empNo, boolean isUpdate) {
        if (isBlank(email)) {
            return;
        }

        boolean isDuplicate = isUpdate
                ? contactDetailRepository.existsByEmailIdAndEmployee_EmpNoNot(email, empNo)
                : contactDetailRepository.existsByEmailId(email);

        if (isDuplicate) {
            log.warn("Duplicate email detected for employee {}: {}", empNo, email);
            throw new DuplicateResourceException("Another employee already uses the email '" + email + "'.");
        }
    }

    /**
     * Check that the given mobile number is not already in use by another employee.
     *
     * @param mobile   the mobile number to check (skipped if blank)
     * @param empNo    employee number of the record being saved (used in update checks)
     * @param isUpdate {@code true} for update operations
     */
    void validateUniqueMobile(String mobile, String empNo, boolean isUpdate) {
        if (isBlank(mobile)) {
            return;
        }

        boolean isDuplicate = isUpdate
                ? contactDetailRepository.existsByMobileNoAndEmployee_EmpNoNot(mobile, empNo)
                : contactDetailRepository.existsByMobileNo(mobile);

        if (isDuplicate) {
            log.warn("Duplicate mobile detected for employee {}: {}", empNo, mobile);
            throw new DuplicateResourceException("Another employee already uses the mobile number '" + mobile + "'.");
        }
    }

    // =========================================================================
    // Status transition helpers
    // =========================================================================

    /**
     * Returns {@code true} if the status represents an active/approved employee.
     *
     * <p>Business Rule: once an employee reaches ACTIVE or APPROVED they cannot
     * regress to a pending state.
     */
    boolean isActiveOrApproved(String status) {
        return "ACTIVE".equalsIgnoreCase(status) || "APPROVED".equalsIgnoreCase(status);
    }

    /**
     * Returns {@code true} if the status represents a pending-approval state.
     *
     * <p>Both "PENDING" and the older alias "APPROVAL PENDING" are recognised.
     */
    boolean isPendingStatus(String status) {
        return "PENDING".equalsIgnoreCase(status) || "APPROVAL PENDING".equalsIgnoreCase(status);
    }

    // =========================================================================
    // Private utilities
    // =========================================================================

    /**
     * Resolve the canonical employee number from the request.
     * The {@code empNo} field takes priority; {@code employeeNo} is used as a fallback
     * to support legacy payload formats.
     */
    String resolveEmpNo(CreateEmployeeRequest request) {
        return request.getEmpNo() != null ? request.getEmpNo() : request.getEmployeeNo();
    }

    /**
     * Collect all {@link ContactDetailDTO} instances from both the singular
     * ({@code contactDetail}) and list ({@code contactDetails}) fields of the request.
     */
    List<ContactDetailDTO> collectContactDetails(CreateEmployeeRequest request) {
        List<ContactDetailDTO> collected = new ArrayList<>();
        if (request.getContactDetails() != null) {
            collected.addAll(request.getContactDetails());
        }
        if (request.getContactDetail() != null) {
            collected.add(request.getContactDetail());
        }
        return collected;
    }

    /** Returns {@code true} if the value is {@code null} or consists only of whitespace. */
    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
