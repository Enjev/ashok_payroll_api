package com.jeevantech.payroll.entity.recruitment;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "recruitment_job_offer")
public class JobOffer extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "application_id", nullable = false)
    private JobApplication jobApplication;

    @Column(name = "offered_salary", precision = 15, scale = 2)
    private BigDecimal offeredSalary;

    @Column(name = "joining_date")
    private LocalDate joiningDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "designation_fk", referencedColumnName = "lookup_id")
    private MasterCommonLookup designation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "division_fk", referencedColumnName = "lookup_id")
    private MasterCommonLookup division;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_fk", referencedColumnName = "lookup_id")
    private MasterCommonLookup department;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_fk", referencedColumnName = "lookup_id")
    private MasterCommonLookup category;

    @Column(name = "pf")
    private Boolean pf = false;

    @Column(name = "pf_details")
    private String pfDetails;

    @Column(name = "esi")
    private Boolean esi = false;

    @Column(name = "esi_details")
    private String esiDetails;

    @Column(name = "voluntary_pf_percentage", precision = 5, scale = 2)
    private BigDecimal voluntaryPfPercentage;

    @Column(name = "travel")
    private Boolean travel = false;

    @Column(name = "travel_details")
    private String travelDetails;

    @Column(name = "food")
    private Boolean food = false;

    @Column(name = "food_details")
    private String foodDetails;

    @Column(name = "residence")
    private Boolean residence = false;

    @Column(name = "residence_details")
    private String residenceDetails;

    @Column(name = "bonus")
    private Boolean bonus = false;

    @Column(name = "bonus_details")
    private String bonusDetails;

    @Column(name = "gratuity")
    private Boolean gratuity = false;

    @Column(name = "gratuity_details")
    private String gratuityDetails;

    @Column(name = "earned_leave")
    private Boolean earnedLeave = false;

    @Column(name = "earned_leave_details")
    private String earnedLeaveDetails;

    @Column(name = "casual_leave")
    private Boolean casualLeave = false;

    @Column(name = "casual_leave_details")
    private String casualLeaveDetails;

    @Column(name = "insurance")
    private Boolean insurance = false;

    @Column(name = "insurance_details")
    private String insuranceDetails;

    @Column(name = "status", nullable = false, length = 50)
    private String status = "PENDING"; // PENDING, ACCEPTED, REJECTED

    @Column(name = "offer_letter_url", length = 1000)
    private String offerLetterUrl;
}
