package com.jeevantech.payroll.dto.request.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Represents the parsed + validated result of a single Excel row during employee import.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeImportRowDTO {

    private int rowNumber;
    private String status; // validate: VALID, FAILED, SKIPPED_EXISTING; confirm: CREATED, FAILED, SKIPPED_EXISTING

    // Bio-Data
    private String empNo;
    private String firstName;
    private String middleName;
    private String lastName;
    private String gender;
    private String dateOfBirth;       // raw string from Excel
    private String maritalStatus;
    private String nationality;
    private String motherTongue;
    private String bloodGroup;

    // Contact
    private String mobileNo;
    private String emailId;
    private String addressText;
    private String pincode;

    // Job Details
    private String dateOfJoining;     // raw string from Excel
    private String department;
    private String designation;
    private String division;
    private String category;
    private String branch;
    private String accommodation;
    private String weekOffDay;       // e.g. "SUNDAY"

    // Bank Details
    private String nameInBank;
    private String accountNumber;
    private String ifscCode;
    private String bankName;
    private String branchName;
    private String accountType;       // Savings / Current

    // KYC
    private String kycType;           // Aadhar / PAN / Passport
    private String kycNumber;
    private String nameInKyc;

    // Benefit Details
    private String isPf;              // Yes / No
    private String pfNo;
    private String isEsi;             // Yes / No
    private String uanNo;
    private String esiNo;
    private String uhIdNo;

    // Validation Errors — list of human-readable error messages for this row
    private List<String> errors;
}
