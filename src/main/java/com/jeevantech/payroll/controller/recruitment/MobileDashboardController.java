package com.jeevantech.payroll.controller.recruitment;

import com.jeevantech.payroll.dto.recruitment.RecruitmentDashboardDTO;
import com.jeevantech.payroll.service.recruitment.JobApplicationService;
import com.jeevantech.payroll.service.recruitment.RecruitmentDashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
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
    public ResponseEntity<RecruitmentDashboardDTO> getOverview() {
        return ResponseEntity.ok(dashboardService.getDashboardOverview());
    }

    @GetMapping("/pipeline")
    public ResponseEntity<com.jeevantech.payroll.dto.recruitment.InterviewPipelineDTO> getInterviewPipeline() {
        return ResponseEntity.ok(applicationService.getInterviewPipeline());
    }
}
