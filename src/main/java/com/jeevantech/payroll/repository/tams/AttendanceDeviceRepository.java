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

    /**
     * Same filter as {@link #search} plus a status and a kind ({@code ""} for any). Used by the
     * machines screen, where "waiting for approval" is a tab of its own.
     */
    @Query(value = "SELECT d FROM AttendanceDevice d LEFT JOIN d.branch b "
            + "WHERE (:status = '' OR d.status = :status OR (:status = 'IN_USE' AND d.status IN ('APPROVED', 'SUSPENDED'))) AND (:kind = '' OR d.deviceKind = :kind) "
            + "AND (:pattern = '' "
            + "OR LOWER(d.deviceName) LIKE :pattern "
            + "OR LOWER(COALESCE(d.locationId, '')) LIKE :pattern "
            + "OR LOWER(COALESCE(d.esslSerial, '')) LIKE :pattern "
            + "OR LOWER(d.deviceUsername) LIKE :pattern "
            + "OR CAST(d.deviceNo AS string) LIKE :pattern "
            + "OR LOWER(COALESCE(b.branchName, '')) LIKE :pattern)",
            countQuery = "SELECT COUNT(d) FROM AttendanceDevice d LEFT JOIN d.branch b "
            + "WHERE (:status = '' OR d.status = :status OR (:status = 'IN_USE' AND d.status IN ('APPROVED', 'SUSPENDED'))) AND (:kind = '' OR d.deviceKind = :kind) "
            + "AND (:pattern = '' "
            + "OR LOWER(d.deviceName) LIKE :pattern "
            + "OR LOWER(COALESCE(d.locationId, '')) LIKE :pattern "
            + "OR LOWER(COALESCE(d.esslSerial, '')) LIKE :pattern "
            + "OR LOWER(d.deviceUsername) LIKE :pattern "
            + "OR CAST(d.deviceNo AS string) LIKE :pattern "
            + "OR LOWER(COALESCE(b.branchName, '')) LIKE :pattern)")
    Page<AttendanceDevice> searchFiltered(@Param("pattern") String pattern, @Param("status") String status,
                                          @Param("kind") String kind, Pageable pageable);

    /** Every row for a serial, archived ones included. Callers pick the live one. */
    List<AttendanceDevice> findByEsslSerialIgnoreCase(String esslSerial);

    /** Machines in use that last called before {@code cutoff} and have not been flagged offline yet. */
    @Query("SELECT d FROM AttendanceDevice d WHERE d.deviceKind = 'ESSL' "
            + "AND d.status IN ('APPROVED', 'SUSPENDED') AND d.lastSeenAt IS NOT NULL "
            + "AND d.lastSeenAt < :cutoff AND d.offlineAlerted = FALSE")
    List<AttendanceDevice> findNewlyOffline(@Param("cutoff") java.time.ZonedDateTime cutoff);

    /** Approved machines that called recently: the ones worth asking for a nightly resend. */
    @Query("SELECT d FROM AttendanceDevice d WHERE d.deviceKind = 'ESSL' AND d.status = 'APPROVED' "
            + "AND d.lastSeenAt IS NOT NULL AND d.lastSeenAt >= :since")
    List<AttendanceDevice> findRecentlySeenApproved(@Param("since") java.time.ZonedDateTime since);

    long countByStatus(String status);

    /** Unapproved machines that have called since {@code since}; older ones no longer take a place in the waiting list. */
    @Query("SELECT COUNT(d) FROM AttendanceDevice d WHERE d.status = 'DISCOVERED' "
            + "AND COALESCE(d.lastSeenAt, d.firstSeenAt) >= :since")
    long countRecentDiscovered(@Param("since") java.time.ZonedDateTime since);

    /** The same, for machines first seen from one address. */
    @Query("SELECT COUNT(d) FROM AttendanceDevice d WHERE d.status = 'DISCOVERED' AND d.firstSeenIp = :ip "
            + "AND COALESCE(d.lastSeenAt, d.firstSeenAt) >= :since")
    long countRecentDiscoveredFromIp(@Param("ip") String ip, @Param("since") java.time.ZonedDateTime since);

    long countByDeviceKindAndStatus(String deviceKind, String status);

    List<AttendanceDevice> findByDeviceKindAndStatusIn(String deviceKind, java.util.Collection<String> statuses);

    Optional<AttendanceDevice> findByEsslSerial(String esslSerial);

    List<AttendanceDevice> findByEsslSerialIn(List<String> esslSerials);

    Optional<AttendanceDevice> findByDeviceNo(Integer deviceNo);

    List<AttendanceDevice> findByDeviceNoIn(List<Integer> deviceNos);
}
