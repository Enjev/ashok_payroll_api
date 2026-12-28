package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.DeviceCommand;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.ZonedDateTime;
import java.util.List;

@Repository
public interface DeviceCommandRepository extends JpaRepository<DeviceCommand, Long> {

    List<DeviceCommand> findByDeviceDeviceIdAndStatusOrderByCommandIdAsc(Long deviceId, String status, Pageable pageable);

    List<DeviceCommand> findByDeviceDeviceIdOrderByCommandIdDesc(Long deviceId, Pageable pageable);

    List<DeviceCommand> findByDeviceDeviceIdAndStatusIn(Long deviceId, java.util.Collection<String> statuses);

    /** The most recent answered command of a type whose payload starts with the given text (one person's reads). */
    java.util.Optional<DeviceCommand> findFirstByDeviceDeviceIdAndCommandTypeAndPayloadStartingWithAndCompletedAtNotNullOrderByCompletedAtDesc(
            Long deviceId, String commandType, String payloadStart);

    java.util.Optional<DeviceCommand> findFirstByDeviceDeviceIdAndCommandTypeAndCompletedAtNotNullOrderByCompletedAtDesc(
            Long deviceId, String commandType);

    java.util.Optional<DeviceCommand> findFirstByCommandTypeAndPayload(String commandType, String payload);

    java.util.Optional<DeviceCommand> findFirstByDeviceDeviceIdAndCommandTypeAndStatusOrderByCommandIdDesc(
            Long deviceId, String commandType, String status);

    boolean existsByDeviceDeviceIdAndCommandTypeAndStatusIn(Long deviceId, String commandType,
                                                            java.util.Collection<String> statuses);

    @Query("SELECT c FROM DeviceCommand c WHERE c.status = 'SENT' AND c.sentAt < :before")
    List<DeviceCommand> findSentBefore(@Param("before") ZonedDateTime before);
}
