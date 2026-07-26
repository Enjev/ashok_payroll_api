package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EducationResponse {
    private String qualification;
    private String department;
    private String universityBoard;
    private String institute;
    private String score;
    private Integer yearPass;

    // ID fields for prefilling dropdowns
    private Integer qualificationId;
    private Integer departmentId;
    private Integer instituteNodeId;
    private Integer universityBoardId;
}
