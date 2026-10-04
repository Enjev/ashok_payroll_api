package com.jeevantech.payroll.dto.request.employee;

import com.jeevantech.payroll.validation.ValidationGroups;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.AssertTrue;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

/**
 * Request DTO for creating or updating an Employee.
 *
 * <p>Validation groups:
 * <ul>
 *   <li>{@link ValidationGroups.FullSave}  – all @NotNull / @NotBlank constraints active (CREATE / UPDATE)</li>
 *   <li>{@link ValidationGroups.DraftSave} – only format/range constraints active (DRAFT save)</li>
 * </ul>
 *
 * <p>Note: {@code empNo} / {@code employeeNo} are intentionally unconstrained here because
 * the controller either injects it from the path variable (PUT) or the service auto-assigns
 * it on first creation.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateEmployeeRequest {

    // Employee number — injected by controller on PUT; auto-assigned on POST.
    // Format check has no group (Default), so it applies to draft and full saves; absent value is allowed.
    @Pattern(regexp = "^[0-9]{4,10}$", message = "Employee number must be 4 to 10 digits")
    private String empNo;
    
    @Pattern(regexp = "^[0-9]{4,10}$", message = "Employee number must be 4 to 10 digits")
    private String employeeNo; // Payload alias

    // -- Name fields --
    // At least one of empName or firstName is required for a full save
    private String empName;
    private String firstName;
    private String middleName;
    private String lastName;

    private String photo; // Base64 encoded or GCS URL
    private String familyPhoto; // Base64 encoded or GCS URL

    // -- Gender --
    // Either gender (string) or genderId (lookup) must be provided on a full save
    private String gender;
    private Integer genderId;

    @JsonIgnore
    @AssertTrue(groups = ValidationGroups.FullSave.class, message = "Employee name or first name is required")
    public boolean isNameValid() {
        return (empName != null && !empName.trim().isEmpty()) || (firstName != null && !firstName.trim().isEmpty());
    }

    @JsonIgnore
    @AssertTrue(groups = ValidationGroups.FullSave.class, message = "Gender is required")
    public boolean isGenderValid() {
        return (gender != null && !gender.trim().isEmpty()) || genderId != null;
    }

    // -- Date of birth --
    @NotNull(groups = ValidationGroups.FullSave.class, message = "Date of birth is required")
    // @Past has no group (Default): checked on draft and full saves when a dob is given.
    @Past(message = "Date of birth must be in the past")
    private LocalDate dob;
    
    @JsonIgnore
    @AssertTrue(message = "Employee must be at least 15 years old")
    public boolean isAgeValid() {
        if (dob == null) return true; // Let @NotNull handle missing dob
        return java.time.Period.between(dob, java.time.LocalDate.now()).getYears() >= 15;
    }

    private String maritalStatus;
    private Integer maritalStatusId;

    private Integer religionId;
    private String religion;

    private Integer nationalityId;
    private String nationality;

    private Integer motherTongueId;
    private String motherTongue;

    private Integer recommendationId;
    private String recommendation;

    private String bloodGroup;

    @Valid
    private FitnessDetailDTO fitnessDetail;

    @Valid
    // Required for full save — at least one contact must be present
    private ContactDetailDTO contactDetail;

    @Valid
    private List<ContactDetailDTO> contactDetails;

    @Valid
    @NotNull(groups = ValidationGroups.FullSave.class, message = "Job details are required")
    private JobDetailDTO jobDetail;

    @Valid
    private List<EducationDetailDTO> educationDetails;

    @Valid
    private List<ExperienceDetailDTO> experienceDetails;

    @Valid
    private BankDetailDTO bankDetail; // Deprecated — use bankDetails

    @Valid
    private List<BankDetailDTO> bankDetails;

    @Valid
    private BenefitDetailDTO benefitDetail;

    @Valid
    private List<FamilyDetailDTO> familyDetails;

    @Valid
    private List<KycDetailDTO> kycDetails;

    private Boolean isUser;
    private Boolean isDraft;

    /**
     * Explicit status override (e.g., DRAFT, PENDING, ACTIVE, INACTIVE).
     * When absent and {@code isDraft=true} the service defaults to DRAFT;
     * otherwise the service defaults to ACTIVE.
     */
    private String status;

    private List<Integer> roleIds;
}
