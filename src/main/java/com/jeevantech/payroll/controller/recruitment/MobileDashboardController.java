package com.jeevantech.payroll.controller.recruitment;

import com.jeevantech.payroll.dto.recruitment.RecruitmentDashboardDTO;
import com.jeevantech.payroll.service.recruitment.JobApplicationService;
import com.jeevantech.payroll.service.recruitment.RecruitmentDashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/mobile/dashboard/recruitment")
@RequiredArgsConstructor
public class MobileDashboardController {

    private final RecruitmentDashboardService dashboardService;
    private final JobApplicationService applicationService;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:VIEW', 'JOB_POSTING:VIEW_ALL', 'JOB_POSTING:VIEW_OWN', 'APPLICATION:VIEW_ALL', 'APPLICATION:VIEW_OWN', 'INTERVIEW:VIEW_ALL', 'INTERVIEW:VIEW_OWN')")
    public ResponseEntity<RecruitmentDashboardDTO> getOverview() {
        return ResponseEntity.ok(dashboardService.getDashboardOverview());
    }

    @GetMapping("/pipeline")
    @PreAuthorize("hasAnyAuthority('RECRUITMENT:VIEW', 'JOB_POSTING:VIEW_ALL', 'JOB_POSTING:VIEW_OWN', 'APPLICATION:VIEW_ALL', 'APPLICATION:VIEW_OWN', 'INTERVIEW:VIEW_ALL', 'INTERVIEW:VIEW_OWN')")
    public ResponseEntity<com.jeevantech.payroll.dto.recruitment.InterviewPipelineDTO> getInterviewPipeline() {
        return ResponseEntity.ok(applicationService.getInterviewPipeline());
    }
}
