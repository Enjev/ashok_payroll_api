package com.jeevantech.payroll.dto.request.employee;

import com.jeevantech.payroll.validation.ValidationGroups;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Job detail DTO for an employee.
 *
 * <p>Validation rules:
 * <ul>
 *   <li>{@code dateOfJoining} is required on {@link ValidationGroups.FullSave} only.</li>
 *   <li>The "not in the future" format constraint applies on both groups so if the date IS
 *       provided it must be valid regardless of save mode.</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JobDetailDTO {

    /** Required for a complete (active) employee record. */
    @NotNull(groups = ValidationGroups.FullSave.class, message = "Date of joining is required")
    // @PastOrPresent has no group (Default): checked on draft and full saves when a date is given.
    @PastOrPresent(message = "Date of joining cannot be a future date")
    private LocalDate dateOfJoining;

    private Integer categoryId;
    private String category;       // Alternative to categoryId

    private Integer divisionId;
    private String division;       // Alternative to divisionId

    private Integer departmentId;
    private String department;     // Alternative to departmentId

    private Integer designationId;
    private String designation;    // Alternative to designationId

    private String reportsNo;      // Manager's employee number
    private String reportsNo2;
    private String reportsNo3;
    private String reportsNo4;
    private String reportsNo5;
    private List<String> reportsNos;

    /** ID of the WEEK_OFF lookup entry (master_common_lookup, category_code = 'WEEK_OFF'). */
    private Integer weekOffDayId;

    private Integer branchId;      // FK to master_branch (TAMS integration)
    private String branch;         // Alternative to branchId

    private BigDecimal ctc;
    private BigDecimal basicSalary;
    private Integer salaryCategoryId;
    private Integer accommodationId;
}
