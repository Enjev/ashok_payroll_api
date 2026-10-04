package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "emp_benefit_detail",
       indexes = {
           @Index(name = "idx_benefit_emp_no", columnList = "emp_no")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpBenefitDetail extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false, unique = true)
    private EmpMaster employee;

    @Column(name = "is_pf")
    @Builder.Default
    private Boolean isPf = false;

    @Column(name = "is_esi")
    @Builder.Default
    private Boolean isEsi = false;

    /** First day PF applies. Empty = no start limit. Only meaningful while {@link #isPf} is true. */
    @Column(name = "pf_effective_from")
    private java.time.LocalDate pfEffectiveFrom;

    /** Last day PF applies. Empty = no end limit. */
    @Column(name = "pf_effective_to")
    private java.time.LocalDate pfEffectiveTo;

    /** First day ESI applies. Empty = no start limit. Only meaningful while {@link #isEsi} is true. */
    @Column(name = "esi_effective_from")
    private java.time.LocalDate esiEffectiveFrom;

    /** Last day ESI applies. Empty = no end limit. */
    @Column(name = "esi_effective_to")
    private java.time.LocalDate esiEffectiveTo;

    @Column(name = "vol_pf_pct", precision = 5, scale = 2)
    @Builder.Default
    private BigDecimal volPfPct = BigDecimal.ZERO;

    @Column(name = "is_travel")
    @Builder.Default
    private Boolean isTravel = false;

    @Column(name = "is_food")
    @Builder.Default
    private Boolean isFood = false;

    @Column(name = "is_residence")
    @Builder.Default
    private Boolean isResidence = false;

    @Column(name = "pf_no", length = 50)
    private String pfNo;

    @Column(name = "uan_no", length = 50)
    private String uanNo;

    @Column(name = "esi_no", length = 50)
    private String esiNo;

    @Column(name = "uh_id_no", length = 50)
    private String uhIdNo;

    /**
     * Object key of the uploaded EPF Form 2 (Revised) nomination PDF.
     * Issued/filed via the EPFO portal, so it is uploaded rather than generated.
     * Only collected when {@link #isPf} is true.
     */
    @Column(name = "epf_form2_doc", length = 500)
    private String epfForm2Doc;

    /**
     * Object key of the uploaded ESIC e-Pehchan card PDF.
     * Printed by the ESIC portal, so it is uploaded rather than generated.
     * Only collected when {@link #isEsi} is true.
     */
    @Column(name = "esic_pehchan_doc", length = 500)
    private String esicPehchanDoc;
}

