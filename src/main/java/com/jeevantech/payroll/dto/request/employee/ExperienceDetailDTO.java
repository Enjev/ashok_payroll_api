package com.jeevantech.payroll.dto.request.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExperienceDetailDTO {
    private Integer experienceDetailId;
    private Integer expDesignationId;
    private Integer companyId;
    private String responsibility;
    private String period;
    private String salary;
    private String specialitySkill;
    private Integer yearsOfExperience;
    private String designation;
    private String companyName;
}
