package com.jeevantech.payroll.service.report.impl;

import com.jeevantech.payroll.dto.response.report.ManualAttendanceReportResponse;
import com.jeevantech.payroll.repository.tams.ManualAttendanceReportRepository;
import com.jeevantech.payroll.repository.tams.projection.ManualAttendanceReportRowProjection;
import com.jeevantech.payroll.service.report.ManualAttendanceReportService;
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
public class ManualAttendanceReportServiceImpl implements ManualAttendanceReportService {

    private final ManualAttendanceReportRepository manualAttendanceReportRepository;

    @Override
    @Transactional(readOnly = true)
    public List<ManualAttendanceReportResponse> getManualAttendanceReport(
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

        List<ManualAttendanceReportRowProjection> projections = manualAttendanceReportRepository.findManualPunchesForReport(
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

        List<ManualAttendanceReportResponse> results = new ArrayList<>(projections.size());
        for (ManualAttendanceReportRowProjection p : projections) {
            results.add(ManualAttendanceReportResponse.builder()
                    .punchId(p.getPunchId())
                    .empNo(p.getEmpNo())
                    .empName(p.getEmpName())
                    .salaryCategory(p.getSalaryCategory())
                    .division(p.getDivision())
                    .department(p.getDepartment())
                    .designation(p.getDesignation())
                    .branchId(p.getBranchId())
                    .branchName(p.getBranchName())
                    .attendDate(p.getAttendDate())
                    .status(p.getStatus())
                    .shiftId(p.getShiftId())
                    .shiftName(p.getShiftName())
                    .punchTime(p.getPunchTime())
                    .punchDirection(p.getPunchDirection())
                    .punchLocation(p.getPunchLocation())
                    .punchSource(p.getPunchSource())
                    .inTime(p.getInTime())
                    .outTime(p.getOutTime())
                    .build());
        }

        return results;
    }
}
