package com.jeevantech.payroll.service.report.impl;

import com.jeevantech.payroll.dto.response.report.AutomaticReportResponse;
import com.jeevantech.payroll.repository.tams.AutomaticReportRepository;
import com.jeevantech.payroll.repository.tams.projection.AutomaticReportRowProjection;
import com.jeevantech.payroll.service.report.AutomaticReportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class AutomaticReportServiceImpl implements AutomaticReportService {

    private final AutomaticReportRepository automaticReportRepository;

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
            String searchTerm) {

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
                searchTerm);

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
}
