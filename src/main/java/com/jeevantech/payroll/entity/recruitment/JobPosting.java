package com.jeevantech.payroll.entity.recruitment;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

@Entity
@Table(name = "recruitment_job_posting")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class JobPosting extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(columnDefinition = "TEXT")
    private String requirements;

    @Column
    private String location;

    @Column(nullable = false)
    private String status = "OPEN";

    @Column(name = "client_name")
    private String clientName;

    @Column(name = "account_manager")
    private String accountManager;

    @Column(name = "date_opened")
    private String dateOpened;

    @Column(name = "job_type")
    private String jobType;

    @Column(name = "work_experience")
    private String workExperience;

    @Column(name = "required_skills", columnDefinition = "TEXT")
    private String requiredSkills;

    @Column(name = "number_of_vacancies")
    private Integer numberOfVacancies;

    @Column(name = "effective_from")
    private String effectiveFrom;

    @Column(name = "effective_to")
    private String effectiveTo;
}
