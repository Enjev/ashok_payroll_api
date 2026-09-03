package com.jeevantech.payroll.dto.request.employee;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelperCertificateRequest {
    @NotBlank(message = "Certificate number is required")
    private String certificateNumber;

    private String certificateUploadUrl;

    @NotNull(message = "Certificate date is required")
    private LocalDate certificateDate;

    @NotNull(message = "Certificate validity period (days) is required")
    @Min(value = 1, message = "Validity days must be at least 1")
    private Integer certificateValidityDays;

    private LocalDate certificateExpiryDate;

    private String notes;
}
