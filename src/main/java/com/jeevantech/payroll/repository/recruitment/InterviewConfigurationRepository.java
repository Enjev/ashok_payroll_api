package com.jeevantech.payroll.repository.recruitment;

import com.jeevantech.payroll.entity.recruitment.InterviewConfiguration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface InterviewConfigurationRepository extends JpaRepository<InterviewConfiguration, Long> {
    List<InterviewConfiguration> findByJobPostingId(Long jobPostingId);
}
