package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "master_company_bank_account",
       indexes = {
           @Index(name = "idx_company_bank_account_company", columnList = "company_id"),
           @Index(name = "idx_company_bank_account_active", columnList = "is_active")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MasterCompanyBankAccount extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "bank_account_id")
    private Integer bankAccountId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private MasterCompany company;

    @Column(name = "bank_name", nullable = false, length = 255)
    private String bankName;

    @Column(name = "ifsc_code", nullable = false, length = 50)
    private String ifscCode;

    @Column(name = "account_number", nullable = false, length = 100)
    private String accountNumber;

    @Column(name = "account_type", nullable = false, length = 50)
    private String accountType;

    @Column(name = "account_purpose", nullable = false, length = 255)
    private String accountPurpose;

    @Column(name = "city", nullable = false, length = 100)
    private String city;

    @Column(name = "status", nullable = false, length = 50)
    @Builder.Default
    private String status = "Active";

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;
}