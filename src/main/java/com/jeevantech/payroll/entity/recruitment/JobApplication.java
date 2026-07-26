package com.jeevantech.payroll.entity.recruitment;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

@Entity
@Table(name = "recruitment_application")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class JobApplication extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "job_posting_id", nullable = false)
    private JobPosting jobPosting;

    @Column(name = "applicant_name", nullable = false)
    private String applicantName;

    @Column(name = "applicant_email", nullable = false)
    private String applicantEmail;

    @Column(name = "applicant_phone")
    private String applicantPhone;

    @Column(name = "photo_url", length = 1000)
    private String photoUrl;

    @Column(name = "gender", length = 50)
    private String gender;

    @Column(name = "date_of_birth")
    private java.time.LocalDate dateOfBirth;

    @Column(name = "marital_status", length = 50)
    private String maritalStatus;

    @Column(name = "nationality", length = 100)
    private String nationality;

    @Column(name = "state", length = 100)
    private String state;

    @Column(name = "mother_tongue", length = 100)
    private String motherTongue;

    @Column(name = "qualification", length = 255)
    private String qualification;

    @Column(name = "experience_years", length = 100)
    private String experienceYears;

    @Column(name = "last_drawn_salary", length = 100)
    private String lastDrawnSalary;

    @Column(name = "expected_salary", length = 100)
    private String expectedSalary;

    @Column(name = "date_of_apply")
    private java.time.LocalDate dateOfApply;

    @Column(name = "resume_url", length = 1000)
    private String resumeUrl;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "interview_configuration_id")
    private InterviewConfiguration interviewConfiguration;

    @Column(name = "current_round")
    private Integer currentRound = 0;

    @Column(name = "interview_schedule_date")
    private java.time.LocalDateTime interviewScheduleDate;

    @Column(nullable = false)
    private String status = "APPLIED";
}
