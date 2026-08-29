package com.jeevantech.payroll.repository.system;

import com.jeevantech.payroll.entity.system.JobRun;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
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

    List<JobRun> findTop50ByOrderByStartedAtDesc();

    Optional<JobRun> findFirstByJobTypeOrderByStartedAtDesc(String jobType);

    Optional<JobRun> findFirstByJobTypeAndPeriodOrderByStartedAtDesc(String jobType, String period);

    Optional<JobRun> findFirstByPeriodOrderByStartedAtDesc(String period);

    @Query("SELECT j FROM JobRun j WHERE " +
           "(:jobType IS NULL OR j.jobType = :jobType) AND " +
           "(:status IS NULL OR j.status = :status) AND " +
           "(:triggerType IS NULL OR j.triggerType = :triggerType) AND " +
           "(:period IS NULL OR j.period LIKE %:period%) " +
           "ORDER BY j.startedAt DESC")
    Page<JobRun> findFilteredJobs(
            @Param("jobType") String jobType,
            @Param("status") String status,
            @Param("triggerType") String triggerType,
            @Param("period") String period,
            Pageable pageable
    );

    long countByStartedAtBetween(LocalDateTime start, LocalDateTime end);

    long countByStatusAndStartedAtBetween(String status, LocalDateTime start, LocalDateTime end);

    long countByStatus(String status);
}
