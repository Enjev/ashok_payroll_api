package com.jeevantech.payroll.dto.response.view;

import lombok.Builder;
import lombok.Data;
import java.util.List;

@Data
@Builder
public class ViewEmployeeResponse {
    private EmployeeBasicView employee;
    private FitnessView employeeFitness;
    private JobView employeeJob;
    private List<EducationView> employeeEducation;
    private List<ExperienceView> employeeExperience;
    private BenefitsView employeeBenefits;
    private List<AddressView> employeeAddress;
    private List<IdProofView> employeeIdProof;
    private List<BankAccView> employeeBankAcc;
    private List<FamilyView> employeeFamilyData;

    // Grade assignment details (populated for Worker category or employees with active grade)
    private java.math.BigDecimal gradeSalary;
    private String gradeAssigned;

    // --- Inner Classes ---

    @Data
    @Builder
    public static class EmployeeBasicView {
        private String employeeNo;
        private String empName;
        private String status;
        private String employeePhotoId;
        private String familyPhoto;
        private String firstName;
        private String middleName;
        private String lastName;
        private String gender;
        private String dateOfBirth;
        private String emailId;
        private String mobileCountryCode; // e.g. +91
        private String mobile;
        private String altMobileCountryCode;
        private String altMobile;
        private String maritalStatus;
        private String nationality;
        private String state;
        private String motherTongue;

        // ID fields for prefilling
        private String resEmailId;
        private String resMobileNo;
        private Integer genderId;
        private Integer maritalStatusId;
        private Integer nationalityId;
        private Integer motherTongueId;
        private Integer recommendationId;
        private Integer religionId;
        private String recommendation;
        private String religion;

        // User account information
        private Boolean isUser;
        private Integer userId;
        private Integer hashpassword; // 0=No, 1=Yes
        private Boolean is2faEnabled;
        private List<Integer> roleIds;
        private List<String> roleNames;
        private List<String> roleDisplayNames;
    }

    @Data
    @Builder
    public static class FitnessView {
        private String bloodGroup;
        private String height;
        private String weight; // Entity uses String
        private String identificationMark1;
        private String identificationMark2;
        private String physicalChallenge; // "Yes" or "No"
        private String handicapCategory;

        // ID fields for prefilling
        private Integer bloodGroupId;
        private Integer handicapCatId;
    }

    @Data
    @Builder
    public static class JobView {
        private String dateOfJoining;
        private String category;
        private String division;
        private String department;
        private String designation;
        private String branchName; // Branch name for display
        private String branchCode; // Branch code for display
        private String reportingTo; // EmpNo
        private String reportingToName; // EmpName
        private String reportingTo2;
        private String reportingToName2;
        private String reportingTo3;
        private String reportingToName3;
        private String reportingTo4;
        private String reportingToName4;
        private String reportingTo5;
        private String reportingToName5;
        private String salaryCategoryName;

        // Structured list for UI
        private List<ManagerViewInfo> reportingManagers;

        // ID fields for prefilling
        private Integer categoryId;
        private Integer divisionId;
        private Integer departmentId;
        private Integer designationId;
        private Integer branchId; // FK to master_branch
        private Integer salaryCategoryId;
        
        // Accommodation and Week Off
        private Integer accommodationId;
        private String accommodationName;
        /** Split list of day names from the WEEK_OFF lookup value — for display. */
        /** Lookup ID of the WEEK_OFF entry — for pre-filling the dropdown on edit. */
        private Integer weekOffDayId;
        /** Human-readable label of the WEEK_OFF lookup entry. */
        private String weekOffDayLabel;

        @Data
        @Builder
        public static class ManagerViewInfo {
            private String empNo;
            private String empName;
            private Integer priority;
        }
    }

    @Data
    @Builder
    public static class EducationView {
        private String qualification;
        private String rank;
        private String department;
        private String institution;
        private String universityBoard;
        private Integer yearOfPass; // or String if needed, spec says Number/String

        // ID fields for prefilling
        private Integer educationDetailId;
        private Integer qualificationId;
        private Integer departmentId;
        private Integer instituteNodeId;
        private Integer universityBoardId;
    }

    @Data
    @Builder
    public static class ExperienceView {
        private String designation;
        private String company;
        private String responsibility;
        private String period;
        private String salary; // Entity uses String
        private String specialitySkill;

        // ID fields for prefilling
        private Integer experienceDetailId;
        private Integer designationId;
        private Integer companyId;
    }

    @Data
    @Builder
    public static class BenefitsView {
        private String pf; // "Yes"/"No"
        private String pfNo;
        private String uanNo;
        private String esi;
        /** ISO dates (yyyy-MM-dd) of the days PF / ESI cover; empty = no limit on that side. */
        private String pfEffectiveFrom;
        private String pfEffectiveTo;
        private String esiEffectiveFrom;
        private String esiEffectiveTo;
        private String esiNo;
        private String uhIdNo;
        private Double voluntaryPfPercent;
        private String travel;
        private String food;
        private String residence;

        /** Presigned URL of the uploaded EPF Form 2 (Revised) PDF, or null. Relevant when pf = "Yes". */
        private String epfForm2Doc;
        /** Presigned URL of the uploaded ESIC e-Pehchan card PDF, or null. Relevant when esi = "Yes". */
        private String esicPehchanDoc;
    }

    @Data
    @Builder
    public static class AddressView {
        private String addressType; // e.g. "Permanent"
        private String address;
        private String townPostal;
        private String district;
        private String state;
        private String nation;
        private String mobileNo;
        private String emailId;
        private String resMobileNo;
        private String resEmailId;

        // ID fields for prefilling
        private Integer currentStateGeoId;
        private Integer countryGeoId;
        private Integer districtGeoId;
    }

    @Data
    @Builder
    public static class IdProofView {
        private String kycType;
        private String nameOnKYC;
        private String kycNo;
        private String expiryDate;
        private String documentPhoto;
        private String documentPhotoBack;

        // ID fields for prefilling
        private Integer kycDetailId;
        private Integer kycTypeId;
    }

    @Data
    @Builder
    public static class BankAccView {
        private String bankName;
        private String branchName;
        private String ifscCode;
        private String nameOnKYC;
        private String accountNo;
        private String status;
        private String accountType; // SALARY, REIMBURSEMENT
        private Boolean isPrimary;
        private String passbookImage;

        // ID fields for prefilling
        private Integer branchId;
    }

    @Data
    @Builder
    public static class FamilyView {
        private String relationName;
        private String relationType;
        private String dateOfBirth;
        private String mobileCountryCode;
        private String mobile;
        private String occupation;
        private String heirshipStatus; // "Yes"/"No"
        private Double heirshipPercent;
        private String uhIdNo;

        // ID fields for prefilling
        private Integer familyDetailId;
        private Integer relationTypeId;
    }
}

