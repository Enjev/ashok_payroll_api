package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.DevicePersonCopy;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DevicePersonCopyRepository extends JpaRepository<DevicePersonCopy, Long> {

    List<DevicePersonCopy> findByTargetDeviceIdAndStatusOrderByCopyIdAsc(Long targetDeviceId, String status);

    boolean existsBySourceDeviceIdAndTargetDeviceIdAndPinAndStatus(Long sourceDeviceId, Long targetDeviceId,
                                                                    String pin, String status);

    /** The latest copies to or from a machine, newest first. */
    @Query("SELECT c FROM DevicePersonCopy c WHERE c.sourceDeviceId = :deviceId OR c.targetDeviceId = :deviceId "
            + "ORDER BY c.copyId DESC")
    List<DevicePersonCopy> findLatestFor(@Param("deviceId") Long deviceId, Pageable pageable);
}
