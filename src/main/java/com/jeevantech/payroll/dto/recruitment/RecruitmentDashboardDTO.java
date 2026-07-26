package com.jeevantech.payroll.dto.recruitment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecruitmentDashboardDTO {
    private long activeJobs;
    private long applicants;
    private long interviews;
    private long submissions;
    private long offers;
    private long hires;
}
