package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterGeoTree;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "emp_contact_detail", indexes = {
        @Index(name = "idx_contact_email", columnList = "email_id"),
        @Index(name = "idx_contact_mobile", columnList = "mobile_no"),
        @Index(name = "idx_contact_emp_no", columnList = "emp_no"),
        @Index(name = "idx_contact_address_type", columnList = "address_type"),
        @Index(name = "idx_contact_is_primary", columnList = "is_primary")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpContactDetail extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false)
    private EmpMaster employee;

    @Column(name = "address_type", length = 20)
    private String addressType; // PERMANENT, CURRENT

    @Column(name = "is_primary")
    @Builder.Default
    private Boolean isPrimary = false;

    @Column(name = "mobile_no", nullable = true, length = 10)
    private String mobileNo;

    @Column(name = "res_mobile_no", length = 15)
    private String resMobileNo;

    @Column(name = "email_id", nullable = true)
    private String emailId;

    @Column(name = "res_email_id", length = 100)
    private String resEmailId;

    @Column(name = "address_text", columnDefinition = "TEXT")
    private String addressText;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "geo_id", referencedColumnName = "geo_id")
    private MasterGeoTree currentStateGeo;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "country_geo_fk", referencedColumnName = "geo_id")
    private MasterGeoTree countryGeo;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "district_geo_fk", referencedColumnName = "geo_id")
    private MasterGeoTree districtGeo;

    @Column(name = "pincode")
    private Integer pincode;
        /**
         * Returns the address text for this contact entity.
         */
        public String getAddress() {
            return addressText;
        }
}
