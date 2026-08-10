package com.jeevantech.payroll.repository.system;

import com.jeevantech.payroll.entity.system.JobRun;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface JobRunRepository extends JpaRepository<JobRun, Long> {
    Optional<JobRun> findByJobTypeAndPeriodAndStatus(String jobType, String period, String status);
}
