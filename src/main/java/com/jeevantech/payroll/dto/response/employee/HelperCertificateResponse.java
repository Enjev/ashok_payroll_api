package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelperCertificateResponse {
    private String empNo;
    private String certificateNumber;
    private String certificateUploadUrl;
    private LocalDate certificateDate;
    private Integer certificateValidityDays;
    private LocalDate certificateExpiryDate;
    private String certificateStatus;
    private String certificateRenewalStatus;
    private String notes;
}
