package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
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

    Optional<AttendanceDevice> findByEsslSerial(String esslSerial);

    List<AttendanceDevice> findByEsslSerialIn(List<String> esslSerials);

    Optional<AttendanceDevice> findByDeviceNo(Integer deviceNo);

    List<AttendanceDevice> findByDeviceNoIn(List<Integer> deviceNos);
}
