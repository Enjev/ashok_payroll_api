package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FitnessResponse {
    private String bloodGroup;
    private String height;
    private String weight;
    private String idMark1;
    private String idMark2;
    private Boolean physicalChallenge;
    private String handicapCategory;

    // ID fields for prefilling dropdowns
    private Integer bloodGroupId;
    private Integer handicapCatId;
}
