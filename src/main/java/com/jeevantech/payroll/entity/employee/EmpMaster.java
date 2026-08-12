package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.envers.Audited;
import org.hibernate.envers.NotAudited;
import org.hibernate.envers.RelationTargetAuditMode;

import com.jeevantech.payroll.entity.auth.AuthRole;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Employee master entity with audit trail.
 * Changes to employee records are tracked in emp_master_aud table.
 */
@Entity
@Table(name = "emp_master", indexes = {
        @Index(name = "idx_emp_master_name", columnList = "emp_name"),
        @Index(name = "idx_emp_master_dob", columnList = "dob")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@org.hibernate.annotations.DynamicUpdate
@Audited
public class EmpMaster extends BaseAuditEntity {

    @Id
    @Column(name = "emp_no", length = 10)
    private String empNo;

    @Column(name = "user_id")
    private Integer userId;

    @Column(name = "emp_name", nullable = false, length = 100)
    private String empName;

    @Column(name = "role_ids", length = 255)
    private String roleIds; // Comma separated role IDs

    @Column(name = "first_name", nullable = false, length = 50)
    private String firstName;

    @Column(name = "middle_name", length = 50)
    private String middleName;

    @Column(name = "last_name", length = 50)
    private String lastName;

    @Column(name = "photo", columnDefinition = "TEXT")
    private String photo; // GCS URL

    @Column(name = "family_photo", columnDefinition = "TEXT")
private String familyPhoto; // GCS URL

    @Column(name = "gender", nullable = true, length = 20)
    private String gender; // Male, Female, Other

    @Column(name = "dob", nullable = true)
    private LocalDate dob;

    @Column(name = "marital_status", length = 20)
    private String maritalStatus; // Single, Married, Divorced, Widowed

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "religion_fk", referencedColumnName = "lookup_id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterCommonLookup religionLookup;

    @Column(name = "status", length = 20)
    private String status; // DRAFT, ACTIVE, INACTIVE

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "nationality_fk", referencedColumnName = "lookup_id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterCommonLookup nationality;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "mother_tongue_fk", referencedColumnName = "lookup_id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterCommonLookup motherTongue;

    // One-to-One relationships (not audited - they have their own audit)
    @Column(name = "recommendation_id")
    private Integer recommendationId;

    @NotAudited
    @OneToOne(mappedBy = "employee", cascade = CascadeType.ALL, orphanRemoval = true)
    private EmpFitnessDetail fitnessDetail;

    @NotAudited
    @OneToOne(mappedBy = "employee", cascade = CascadeType.ALL, orphanRemoval = true)
    private EmpJobDetail jobDetail;

    @NotAudited
    @OneToOne(mappedBy = "employee", cascade = CascadeType.ALL, orphanRemoval = true)
    private EmpBenefitDetail benefitDetail;

    // One-to-Many relationships (not audited - they have their own audit)
    @NotAudited
    @OneToMany(mappedBy = "employee", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<EmpBankDetail> bankDetails; // Multiple bank accounts (SALARY, REIMBURSEMENT)

    @NotAudited
    @OneToMany(mappedBy = "employee", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<EmpContactDetail> contactDetails; // Multiple addresses (PERMANENT, CURRENT)

    @NotAudited
    @OneToMany(mappedBy = "employee", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<EmpEducationDetail> educationDetails;

    @NotAudited
    @OneToMany(mappedBy = "employee", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<EmpExperienceDetail> experienceDetails;

    @NotAudited
    @OneToMany(mappedBy = "employee", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<EmpKycDetail> kycDetails;

    @NotAudited
    @OneToMany(mappedBy = "employee", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<EmpFamilyDetail> familyDetails;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
        name = "emp_master_roles",
        joinColumns = @JoinColumn(name = "emp_no"),
        inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    @Builder.Default
    private Set<AuthRole> roles = new HashSet<>();

    // Helper method to get primary contact
    public EmpContactDetail getPrimaryContact() {
        if (contactDetails == null || contactDetails.isEmpty()) {
            return null;
        }
        return contactDetails.stream()
                .filter(c -> Boolean.TRUE.equals(c.getIsPrimary()))
                .findFirst()
                .orElse(contactDetails.get(0));
    }

    // Helper method to get contact by type
    public EmpContactDetail getContactByType(String addressType) {
        if (contactDetails == null || contactDetails.isEmpty()) {
            return null;
        }
        return contactDetails.stream()
                .filter(c -> addressType.equals(c.getAddressType()))
                .findFirst()
                .orElse(null);
    }

    // Helper method to get primary bank account
    public EmpBankDetail getPrimaryBankAccount() {
        if (bankDetails == null || bankDetails.isEmpty()) {
            return null;
        }
        return bankDetails.stream()
                .filter(b -> Boolean.TRUE.equals(b.getIsPrimary()))
                .findFirst()
                .orElse(bankDetails.get(0));
    }

    // Helper method to get bank account by type
    public EmpBankDetail getBankAccountByType(String accountType) {
        if (bankDetails == null || bankDetails.isEmpty()) {
            return null;
        }
        return bankDetails.stream()
                .filter(b -> accountType.equals(b.getAccountType()))
                .findFirst()
                .orElse(null);
    }
}
