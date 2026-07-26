package com.jeevantech.payroll.entity.recruitment;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.List;

@Entity
@Table(name = "recruitment_interview_configuration")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class InterviewConfiguration extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(name = "department_name")
    private String departmentName;

    @Column(name = "job_title")
    private String jobTitle;

    @Column(name = "applicant_name")
    private String applicantName;

    @Column(name = "from_date")
    private LocalDate fromDate;

    @Column(name = "to_date")
    private LocalDate toDate;

    @Column(name = "from_time", length = 50)
    private String fromTime;

    @Column(name = "to_time", length = 50)
    private String toTime;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "job_posting_id", nullable = false)
    private JobPosting jobPosting;

    @Column(name = "number_of_rounds", nullable = false)
    private Integer numberOfRounds = 1;

    @ElementCollection
    @CollectionTable(name = "recruitment_interview_interviewers", joinColumns = @JoinColumn(name = "interview_configuration_id"))
    @Column(name = "interviewer")
    private List<String> interviewers;

    @Column(nullable = false)
    private String status = "OPEN";
}
