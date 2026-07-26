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
public class KycResponse {
    private String kycType;
    private String nameInKyc;
    private String kycNo;
    private LocalDate expiryDate;
    private String attachment;
    private String issuingAuthority;
    private LocalDate issueDate;

    // ID fields for prefilling dropdowns
    private Integer kycTypeId;
}
