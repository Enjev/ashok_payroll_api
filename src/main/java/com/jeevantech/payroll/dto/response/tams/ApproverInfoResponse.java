package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Response object containing employee's approver information")
public class ApproverInfoResponse {

    @Schema(description = "Approver employee number", example = "EMP002")
    private String approverEmpNo;

    @Schema(description = "Approver name", example = "Jane Manager")
    private String approverName;

    @Schema(description = "Approver designation", example = "Team Lead")
    private String approverDesignation;

    @Schema(description = "Whether approver was found", example = "true")
    private boolean approverFound;

    @Schema(description = "Message if no approver found", example = "No reporting manager configured")
    private String message;

    @Schema(description = "List of all reporting managers")
    private List<ApproverDetail> approvers;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ApproverDetail {
        private String empNo;
        private String name;
        private String designation;
    }

    /**
     * DTO Projection used by EmpReportingManagerRepository for efficient
     * single-query fetching of manager info. Avoids loading full entities.
     */
    public interface Projection {
        String getManagerEmpNo();
        String getManagerName();
        String getDesignation();
    }
}
