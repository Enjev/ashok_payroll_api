package com.jeevantech.payroll.repository.recruitment;

import com.jeevantech.payroll.entity.recruitment.JobPosting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface JobPostingRepository extends JpaRepository<JobPosting, Long> {
    List<JobPosting> findByStatus(String status);
    List<JobPosting> findByStatusIn(List<String> statuses);
    long countByStatusIn(List<String> statuses);
}
