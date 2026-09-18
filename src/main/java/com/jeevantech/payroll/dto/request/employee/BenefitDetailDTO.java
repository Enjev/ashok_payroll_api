package com.jeevantech.payroll.dto.request.employee;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BenefitDetailDTO {
    private Boolean isPf;
    private Boolean isEsi;

    @DecimalMin(value = "0.0", message = "Voluntary PF percentage must be between 0 and 12")
    @DecimalMax(value = "12.0", message = "Voluntary PF percentage must be between 0 and 12")
    private BigDecimal volPfPct;

    private Boolean isTravel;
    private Boolean isFood;
    private Boolean isResidence;
    private String pfNo;
    private String uanNo;
    private String esiNo;
    private String uhIdNo;

    /** Object key from POST /files/upload?type=epfForm2 — only collected when isPf is true. */
    private String epfForm2Doc;

    /** Object key from POST /files/upload?type=esicPehchan — only collected when isEsi is true. */
    private String esicPehchanDoc;

    public static BenefitDetailDTO fromJson(String json) {
        // Assuming you have a JSON library to parse the JSON string
        // This is just a placeholder for the actual implementation
        return new BenefitDetailDTO();
    }
}

