package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.DeviceFace;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DeviceFaceRepository extends JpaRepository<DeviceFace, Long> {

    Optional<DeviceFace> findByDeviceIdAndPinAndTemplateFormatAndBioTypeAndFaceNoAndFaceIndex(
            Long deviceId, String pin, String templateFormat, Integer bioType, Integer faceNo, Integer faceIndex);

    List<DeviceFace> findByDeviceIdAndPinOrderByTemplateFormatAscBioTypeAscFaceNoAscFaceIndexAsc(Long deviceId, String pin);

    /** How many faces each person has on a machine: a face is counted once, however many templates it has. */
    @Query("SELECT f.pin, COUNT(DISTINCT f.faceNo) FROM DeviceFace f WHERE f.deviceId = :deviceId GROUP BY f.pin")
    List<Object[]> countByPin(@Param("deviceId") Long deviceId);

    @Modifying
    @Query("DELETE FROM DeviceFace f WHERE f.deviceId = :deviceId AND f.pin = :pin")
    int deleteForPin(@Param("deviceId") Long deviceId, @Param("pin") String pin);
}
