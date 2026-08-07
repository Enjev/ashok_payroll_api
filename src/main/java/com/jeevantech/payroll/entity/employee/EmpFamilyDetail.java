package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "emp_family_detail",
       indexes = {
           @Index(name = "idx_family_emp_no", columnList = "emp_no")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpFamilyDetail extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false)
    private EmpMaster employee;

    @Column(name = "relation_name", nullable = false, length = 100)
    private String relationName;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "relation_type_fk", referencedColumnName = "lookup_id", nullable = false)
    private MasterCommonLookup relationType;

    @Column(name = "dob")
    private LocalDate dob;

    @Column(name = "heirship_status")
    @Builder.Default
    private Boolean heirshipStatus = false;

    @Column(name = "heirship_pct", precision = 5, scale = 2)
    @Builder.Default
    private BigDecimal heirshipPct = BigDecimal.ZERO;

    @Column(name = "occupation", length = 100)
    private String occupation;

    @Column(name = "mobile_no", length = 15)
    private String mobileNo;

    @Column(name = "uh_id_no", length = 50)
    private String uhIdNo;
}

