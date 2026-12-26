package com.jeevantech.payroll.service.report.impl;

import com.jeevantech.payroll.dto.response.report.AutomaticReportResponse;
import com.jeevantech.payroll.dto.response.report.ReportDeviceOption;
import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import com.jeevantech.payroll.repository.tams.AutomaticReportRepository;
import com.jeevantech.payroll.repository.tams.projection.AutomaticReportRowProjection;
import com.jeevantech.payroll.service.report.AutomaticReportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class AutomaticReportServiceImpl implements AutomaticReportService {

    private final AutomaticReportRepository automaticReportRepository;
    private final AttendanceDeviceRepository attendanceDeviceRepository;

    @Override
    @Transactional(readOnly = true)
    public List<AutomaticReportResponse> getAutomaticReport(
            LocalDate startDate,
            LocalDate endDate,
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer designationId,
            Integer salaryCategoryId,
            Integer shiftId,
            String punchDirection,
            String searchTerm,
            Long deviceId) {

        if (startDate == null) {
            startDate = LocalDate.now();
        }
        if (endDate == null) {
            endDate = startDate;
        }
        if (startDate.isAfter(endDate)) {
            LocalDate temp = startDate;
            startDate = endDate;
            endDate = temp;
        }

        if (searchTerm != null) {
            searchTerm = searchTerm.trim();
            if (searchTerm.isEmpty()) {
                searchTerm = null;
            }
        }

        if (punchDirection != null) {
            punchDirection = punchDirection.trim().toUpperCase();
            if (punchDirection.isEmpty() || "ALL".equals(punchDirection)) {
                punchDirection = null;
            }
        }

        boolean deviceFilter = deviceId != null;
        // The IN list may not be empty even when it is not used.
        List<String> deviceKeys = List.of("");
        if (deviceFilter) {
            AttendanceDevice device = attendanceDeviceRepository.findById(deviceId)
                    .orElseThrow(() -> new ResourceNotFoundException("Device not found with ID: " + deviceId));
            deviceKeys = List.copyOf(punchDeviceKeys(device));
        }

        List<AutomaticReportRowProjection> projections = automaticReportRepository.findRawPunchesForReport(
                startDate,
                endDate,
                branchId,
                divisionId,
                departmentId,
                designationId,
                salaryCategoryId,
                shiftId,
                punchDirection,
                searchTerm,
                deviceFilter,
                deviceKeys);

        List<AutomaticReportResponse> results = new ArrayList<>(projections.size());
        for (AutomaticReportRowProjection p : projections) {
            results.add(AutomaticReportResponse.builder()
                    .punchId(p.getPunchId())
                    .empNo(p.getEmpNo())
                    .empName(p.getEmpName())
                    .salaryCategory(p.getSalaryCategory())
                    .division(p.getDivision())
                    .department(p.getDepartment())
                    .designation(p.getDesignation())
                    .branchId(p.getBranchId())
                    .branchName(p.getBranchName())
                    .shiftId(p.getShiftId())
                    .shiftName(p.getShiftName())
                    .punchTime(p.getPunchTime())
                    .punchDirection(p.getPunchDirection())
                    .deviceId(p.getDeviceId())
                    .deviceName(p.getDeviceName())
                    .punchLocation(p.getPunchLocation())
                    .punchSource(p.getPunchSource())
                    .build());
        }

        return results;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReportDeviceOption> deviceOptions() {
        return attendanceDeviceRepository.findAll().stream()
                .filter(d -> !AttendanceDevice.Status.DISCOVERED.equals(d.getStatus())
                        && !AttendanceDevice.Status.REJECTED.equals(d.getStatus()))
                .sorted(Comparator.comparing((AttendanceDevice d) -> AttendanceDevice.Status.ARCHIVED.equals(d.getStatus()))
                        .thenComparing(d -> d.getDeviceName() == null ? "" : d.getDeviceName(), String.CASE_INSENSITIVE_ORDER))
                .map(d -> ReportDeviceOption.builder()
                        .deviceId(d.getDeviceId())
                        .deviceName(d.getDeviceName())
                        .deviceNo(d.getDeviceNo())
                        .esslSerial(d.getEsslSerial())
                        .status(d.getStatus())
                        .build())
                .toList();
    }

    /**
     * What a punch's device_id holds when it came from this machine: the old sync and the machine's own
     * push write "eSSL-" plus the serial or the machine number; a kiosk writes its login name. Bare numbers
     * are left out: they could be another machine's number.
     */
    static Set<String> punchDeviceKeys(AttendanceDevice device) {
        Set<String> keys = new LinkedHashSet<>();
        if (device.getEsslSerial() != null && !device.getEsslSerial().isBlank()) {
            keys.add("eSSL-" + device.getEsslSerial());
            keys.add(device.getEsslSerial());
        }
        if (device.getDeviceNo() != null) {
            keys.add("eSSL-" + device.getDeviceNo());
        }
        if (device.getDeviceUsername() != null && !device.getDeviceUsername().isBlank()) {
            keys.add(device.getDeviceUsername());
        }
        if (keys.isEmpty()) {
            keys.add(String.valueOf(device.getDeviceId()));
        }
        return keys;
    }
}
