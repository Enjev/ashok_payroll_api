package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EsslSyncRunLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EsslSyncRunLogRepository extends JpaRepository<EsslSyncRunLog, Long> {

    /**
     * Last 20 sync runs ordered newest-first.
     * Used by GET /api/v1/attendance/sync/status to populate the recent-runs list.
     */
    List<EsslSyncRunLog> findTop20ByOrderByReceivedAtDesc();

    /**
     * Most recent single run — used to quickly report the current health status.
     */
    Optional<EsslSyncRunLog> findFirstByOrderByReceivedAtDesc();
}
