package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "master_branch",
       indexes = {
           @Index(name = "idx_branch_code", columnList = "branch_code", unique = true),
           @Index(name = "idx_branch_company", columnList = "company_id"),
           @Index(name = "idx_branch_active", columnList = "is_active")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MasterBranch extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "branch_id")
    private Integer branchId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private MasterCompany company;

    @Column(name = "branch_code", nullable = false, unique = true, length = 20)
    private String branchCode;

    @Column(name = "branch_name", nullable = false, length = 255)
    private String branchName;

    @Column(name = "address", columnDefinition = "TEXT")
    private String address;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "geo_id", referencedColumnName = "geo_id")
    private MasterGeoTree geoLocation;

    @Column(name = "phone", length = 20)
    private String phone;

    @Column(name = "email", length = 255)
    private String email;

    @Column(name = "is_head_office", nullable = false)
    @Builder.Default
    private Boolean isHeadOffice = false;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    /** Printed on the personal-file report (Appointment Letter, Form F, EPF Form 2). Blank = hand-signed. */
    @Column(name = "signatory_name", length = 255)
    private String signatoryName;

    /** e.g. "HR Manager". Printed alongside {@link #signatoryName} on the same forms. */
    @Column(name = "signatory_designation", length = 100)
    private String signatoryDesignation;
}

