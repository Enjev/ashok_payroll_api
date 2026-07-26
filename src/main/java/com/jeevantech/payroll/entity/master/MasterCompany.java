package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "master_company",
       indexes = {
           @Index(name = "idx_company_code", columnList = "company_code", unique = true),
           @Index(name = "idx_company_active", columnList = "is_active")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MasterCompany extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "company_id")
    private Integer companyId;

    @Column(name = "company_code", nullable = false, unique = true, length = 20)
    private String companyCode;

    @Column(name = "company_name", nullable = false, length = 255)
    private String companyName;

    @Column(name = "company_reg_no", length = 50)
    private String companyRegNo;

    @Column(name = "gst_no", length = 20)
    private String gstNo;

    @Column(name = "pan_no", length = 10)
    private String panNo;

    @Column(name = "cin_no", length = 25)
    private String cinNo;

    @Column(name = "pf_reg_no", length = 50)
    private String pfRegNo;

    @Column(name = "esi_reg_no", length = 50)
    private String esiRegNo;

    @Column(name = "eb_service_no", length = 50)
    private String ebServiceNo;

    @Column(name = "logo")
    private String logo;

    @Column(name = "website", length = 255)
    private String website;

    @Column(name = "email", length = 255)
    private String email;

    @Column(name = "phone", length = 20)
    private String phone;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;
}

