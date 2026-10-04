package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AttendanceDeviceRepository extends JpaRepository<AttendanceDevice, Long> {

    Optional<AttendanceDevice> findByDeviceUsername(String deviceUsername);

    Optional<AttendanceDevice> findByAndroidDeviceId(String androidDeviceId);

    boolean existsByDeviceUsername(String deviceUsername);

    List<AttendanceDevice> findByIsActiveTrue();

    List<AttendanceDevice> findByBranchBranchIdAndIsActiveTrue(Integer branchId);

    Page<AttendanceDevice> findByIsActiveTrue(Pageable pageable);

    Page<AttendanceDevice> findAll(Pageable pageable);

    /**
     * Device list filtered by a free-text term. {@code pattern} is a lower-cased {@code %term%}
     * LIKE pattern, or the empty string for "no search" (an empty string instead of null keeps
     * Postgres from having to infer the type of a null parameter). Matches the device name, the
     * numeric machine number (the "code" shown on screen), the eSSL serial, the username, the
     * location id and the branch name.
     */
    @Query(value = "SELECT d FROM AttendanceDevice d LEFT JOIN d.branch b "
            + "WHERE (:pattern = '' "
            + "OR LOWER(d.deviceName) LIKE :pattern "
            + "OR LOWER(COALESCE(d.locationId, '')) LIKE :pattern "
            + "OR LOWER(COALESCE(d.esslSerial, '')) LIKE :pattern "
            + "OR LOWER(d.deviceUsername) LIKE :pattern "
            + "OR CAST(d.deviceNo AS string) LIKE :pattern "
            + "OR LOWER(COALESCE(b.branchName, '')) LIKE :pattern)",
            countQuery = "SELECT COUNT(d) FROM AttendanceDevice d LEFT JOIN d.branch b "
            + "WHERE (:pattern = '' "
            + "OR LOWER(d.deviceName) LIKE :pattern "
            + "OR LOWER(COALESCE(d.locationId, '')) LIKE :pattern "
            + "OR LOWER(COALESCE(d.esslSerial, '')) LIKE :pattern "
            + "OR LOWER(d.deviceUsername) LIKE :pattern "
            + "OR CAST(d.deviceNo AS string) LIKE :pattern "
            + "OR LOWER(COALESCE(b.branchName, '')) LIKE :pattern)")
    Page<AttendanceDevice> search(@Param("pattern") String pattern, Pageable pageable);

    Optional<AttendanceDevice> findByEsslSerial(String esslSerial);

    List<AttendanceDevice> findByEsslSerialIn(List<String> esslSerials);

    Optional<AttendanceDevice> findByDeviceNo(Integer deviceNo);

    List<AttendanceDevice> findByDeviceNoIn(List<Integer> deviceNos);
}
