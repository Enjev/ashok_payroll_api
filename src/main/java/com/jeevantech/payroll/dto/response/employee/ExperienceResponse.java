package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExperienceResponse {
    private String designation;
    private String company;
    private String responsibility;
    private String period;
    private String salary;
    private String specialitySkill;

    // ID fields for prefilling dropdowns
    private Integer designationId;
    private Integer companyId;
}
