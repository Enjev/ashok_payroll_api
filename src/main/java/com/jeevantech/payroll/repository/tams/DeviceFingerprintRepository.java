package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.DeviceFingerprint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface DeviceFingerprintRepository extends JpaRepository<DeviceFingerprint, Long> {

    Optional<DeviceFingerprint> findByDeviceIdAndPinAndFingerIndex(Long deviceId, String pin, Integer fingerIndex);

    List<DeviceFingerprint> findByDeviceIdAndPinInOrderByPinAscFingerIndexAsc(Long deviceId, Collection<String> pins);

    /** How many fingers are stored per person for one machine: rows of [pin, count]. */
    @Query("SELECT f.pin, COUNT(f) FROM DeviceFingerprint f WHERE f.deviceId = :deviceId GROUP BY f.pin")
    List<Object[]> countByPin(@Param("deviceId") Long deviceId);

    @Modifying
    @Query("DELETE FROM DeviceFingerprint f WHERE f.deviceId = :deviceId AND f.pin = :pin")
    int deleteForPin(@Param("deviceId") Long deviceId, @Param("pin") String pin);
}
