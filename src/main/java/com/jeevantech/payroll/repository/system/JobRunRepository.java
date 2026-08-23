package com.jeevantech.payroll.repository.system;

import com.jeevantech.payroll.entity.system.JobRun;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface JobRunRepository extends JpaRepository<JobRun, Long> {
    Optional<JobRun> findByJobTypeAndPeriodAndStatus(String jobType, String period, String status);

    /**
     * Rows still marked RUNNING but started long enough ago that the process which owned
     * them cannot still be alive. Used by the startup reaper — each orphan permanently
     * holds the (job_type, period) lock, so leaving them blocks that job forever.
     */
    @Query("SELECT j FROM JobRun j WHERE j.status = 'RUNNING' AND j.startedAt < :cutoff")
    List<JobRun> findStaleRunning(@Param("cutoff") LocalDateTime cutoff);
}
