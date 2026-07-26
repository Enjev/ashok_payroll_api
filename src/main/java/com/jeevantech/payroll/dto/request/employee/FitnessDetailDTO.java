package com.jeevantech.payroll.dto.request.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FitnessDetailDTO {
    private Integer bloodGroupId;
    private String height;
    private String weight;
    private String idMark1;
    private String idMark2;
    private Boolean physicalChallenge;
    private Integer handicapCatId;
    private String bloodGroup;
    private String handicapCategory;
}
