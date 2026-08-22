package com.jeevantech.payroll.service.report;

import java.time.LocalDate;

/**
 * Fields the personal-file report templates bind to. One record per employee
 * per generation — assembled fresh from live entities in {@link PersonalFileDataService},
 * never persisted itself (only the rendered PDF is cached, in emp_personal_file_report).
 */
public record PersonalFileReportData(
        String companyName,
        String empNo,
        String empName,
        String designation,
        LocalDate dateOfJoining,
        LocalDate dob,
        String fatherOrHusbandName,
        String gender,
        String religion,
        String educationQualification,
        String jobAppliedFor,
        String presentAddress,
        String permanentAddress,
        String mobileNumber,
        String bloodGroup,
        String photoUrl
) {
}
