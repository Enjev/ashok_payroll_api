package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.DeviceUser;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface DeviceUserRepository extends JpaRepository<DeviceUser, Long> {

    Optional<DeviceUser> findByDeviceIdAndPin(Long deviceId, String pin);

    List<DeviceUser> findByDeviceId(Long deviceId);

    List<DeviceUser> findByDeviceIdAndPinIn(Long deviceId, Collection<String> pins);

    @Modifying
    @Query("DELETE FROM DeviceUser u WHERE u.deviceId = :deviceId AND u.pin = :pin")
    int deleteOne(@Param("deviceId") Long deviceId, @Param("pin") String pin);

    /** After the machine has sent its whole list again, whoever it did not mention is no longer on it. */
    @Modifying
    @Query("DELETE FROM DeviceUser u WHERE u.deviceId = :deviceId AND u.lastSeenAt < :before")
    int deleteNotSeenSince(@Param("deviceId") Long deviceId, @Param("before") ZonedDateTime before);
}
