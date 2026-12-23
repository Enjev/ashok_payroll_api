package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.DeviceHeartbeat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.ZonedDateTime;
import java.util.List;

@Repository
public interface DeviceHeartbeatRepository extends JpaRepository<DeviceHeartbeat, Long> {

    @Query("SELECT h FROM DeviceHeartbeat h WHERE h.deviceId = :deviceId AND h.receivedAt >= :since "
            + "ORDER BY h.receivedAt ASC")
    List<DeviceHeartbeat> findSince(@Param("deviceId") Long deviceId, @Param("since") ZonedDateTime since);

    @Modifying
    @Query("DELETE FROM DeviceHeartbeat h WHERE h.receivedAt < :before")
    int deleteOlderThan(@Param("before") ZonedDateTime before);
}
