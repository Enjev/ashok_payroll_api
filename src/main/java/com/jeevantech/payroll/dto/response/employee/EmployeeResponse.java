package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeResponse {
    private String empNo;
    private String empName;
    private String status;
    private String firstName; // New
    private String middleName;
    private String lastName; // New

    private String photo;
    private String familyPhoto;

    private String gender;
    private Integer genderId; // New

    private LocalDate dob;

    private String maritalStatus;
    private Integer maritalStatusId; // New

    private Integer religionId;
    private String religion;

    
    private String nationality;
    private Integer nationalityId; // New

    private String motherTongue;
    private Integer motherTongueId; // New

    private FitnessResponse fitnessDetail;
    private ContactResponse contactDetail; // Backward compatible - primary contact
    private List<ContactResponse> contactDetails; // Multiple addresses (PERMANENT, CURRENT)
    private JobResponse jobDetail;
    private BankResponse bankDetail; // Backward compatible - primary bank account
    private List<BankResponse> bankDetails; // Multiple bank accounts (SALARY, REIMBURSEMENT)
    private BenefitResponse benefitDetail;

    private List<EducationResponse> educationDetails;
    private List<ExperienceResponse> experienceDetails;
    private List<FamilyResponse> familyDetails;
    private List<KycResponse> kycDetails;

    private Boolean isUser;
    private Integer userId;
    private List<Integer> roleIds;

    private Integer recommendationId;
    private String recommendation;
}
