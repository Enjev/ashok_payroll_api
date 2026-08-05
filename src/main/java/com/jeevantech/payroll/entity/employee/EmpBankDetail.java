package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterBank;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "emp_bank_detail", indexes = {
        @Index(name = "idx_bank_emp_no", columnList = "emp_no"),
        @Index(name = "idx_bank_ac_no", columnList = "ac_no"),
        @Index(name = "idx_bank_account_type", columnList = "account_type"),
        @Index(name = "idx_bank_is_primary", columnList = "is_primary")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpBankDetail extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false)
    private EmpMaster employee;

    @Column(name = "bank_id")
    private Integer bankId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bank_id", insertable = false, updatable = false)
    private MasterBank bank;

    @Column(name = "name_in_bank", nullable = true, length = 100)
    private String nameInBank;

    @Column(name = "ac_no", nullable = true, length = 18)
    private String acNo;

    @Column(name = "branch_name", length = 100)
    private String branchName;

    @Column(name = "ifsc_code", length = 11)
    private String ifscCode;

    @Column(name = "status", length = 20)
    @Builder.Default
    private String status = "Operative"; // Operative, In-operative

    @Column(name = "account_type", length = 20)
    @Builder.Default
    private String accountType = "SALARY"; // SALARY, REIMBURSEMENT

    @Column(name = "is_primary")
    @Builder.Default
    private Boolean isPrimary = false;

    @Column(name = "passbook_image", columnDefinition = "TEXT")
    private String passbookImage; // URL or path for passbook image
}
