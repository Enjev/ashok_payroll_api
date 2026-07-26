package com.jeevantech.payroll.repository.recruitment;

import com.jeevantech.payroll.entity.recruitment.JobApplication;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface JobApplicationRepository extends JpaRepository<JobApplication, Long> {
    @EntityGraph(attributePaths = {"jobPosting", "interviewConfiguration"})
    List<JobApplication> findAll();

    @EntityGraph(attributePaths = {"jobPosting", "interviewConfiguration"})
    List<JobApplication> findByJobPostingId(Long jobPostingId);

    @EntityGraph(attributePaths = {"jobPosting", "interviewConfiguration"})
    List<JobApplication> findByApplicantEmail(String applicantEmail);

    long countByJobPostingId(Long jobPostingId);
    long countByStatus(String status);
    long countByStatusStartingWith(String statusPrefix);
    
    boolean existsByInterviewConfigurationIdAndCurrentRoundGreaterThan(Long interviewConfigurationId, Integer currentRound);

    @org.springframework.data.jpa.repository.Query("SELECT j.jobPosting.id, COUNT(j) FROM JobApplication j GROUP BY j.jobPosting.id")
    List<Object[]> countApplicationsGroupedByJob();

    @EntityGraph(attributePaths = {"jobPosting", "interviewConfiguration"})
    List<JobApplication> findByInterviewConfigurationIsNotNullAndInterviewScheduleDateIsNotNullAndStatusStartingWith(String statusPrefix);
    
    @EntityGraph(attributePaths = {"jobPosting", "interviewConfiguration"})
    List<JobApplication> findByInterviewConfigurationIsNotNullAndInterviewScheduleDateIsNullAndStatusStartingWith(String statusPrefix);
    
    @EntityGraph(attributePaths = {"jobPosting", "interviewConfiguration"})
    List<JobApplication> findByStatusIn(List<String> statuses);
}
