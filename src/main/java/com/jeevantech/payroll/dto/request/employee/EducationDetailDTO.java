package com.jeevantech.payroll.dto.request.employee;

import com.jeevantech.payroll.validation.ValidationGroups;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Education detail DTO for an employee.
 *
 * <p>Validation rules:
 * <ul>
 *   <li>{@code yearPass} range is checked on both groups — Bean Validation skips the
 *       constraint automatically when the value is null, so no {@code @NotNull} is
 *       needed alongside it for the draft case.</li>
 *   <li>{@code qualificationId} / {@code qualification} are intentionally unconstrained
 *       because either an ID or a string lookup name may be supplied.</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EducationDetailDTO {

    private Integer educationDetailId;

    // Accept either an ID or a name for qualification
    private Integer qualificationId;
    private String qualification; // Alternative to qualificationId (string lookup)

    private Integer clgDepartment;
    private String academicDepartmentId; // Alternative field name

    private Integer instituteNodeId;
    private String instituteName; // Alternative to instituteNodeId

    private Integer universityBoardId;
    private String universityBoard; // Alternative to universityBoardId

    private String score;
    private Double percentage; // Alternative to score

    private String specialization;

    @Min(
        value = 1950,
        groups = {ValidationGroups.DraftSave.class, ValidationGroups.FullSave.class},
        message = "Year of passing must be after 1950"
    )
    @Max(
        value = 2100,
        groups = {ValidationGroups.DraftSave.class, ValidationGroups.FullSave.class},
        message = "Year of passing must be before 2100"
    )
    private Integer yearPass;

    private Integer passingYear; // Alternative to yearPass
}
