package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

@Entity
@Table(name = "emp_kyc_detail",
       indexes = {
           @Index(name = "idx_kyc_emp_no", columnList = "emp_no")
       },
       uniqueConstraints = {
           @UniqueConstraint(name = "unique_emp_kyc_type", columnNames = {"emp_no", "kyc_type_fk"})
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpKycDetail extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false)
    private EmpMaster employee;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "kyc_type_fk", referencedColumnName = "lookup_id", nullable = true)
    private MasterCommonLookup kycType;

    @Column(name = "name_in_kyc", nullable = true, length = 100)
    private String nameInKyc;

    @Column(name = "kyc_no", nullable = true, length = 50)
    private String kycNo;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    @Column(name = "attachment", columnDefinition = "TEXT")
    private String attachment; // GCS URL

    @Column(name = "attachment_back", columnDefinition = "TEXT")
    private String attachmentBack; // GCS URL

    @Column(name = "issuing_authority", length = 100)
    private String issuingAuthority;

    @Column(name = "issue_date")
    private LocalDate issueDate;
}

