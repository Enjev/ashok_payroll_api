package com.jeevantech.payroll.dto.request.employee;

import com.jeevantech.payroll.validation.ValidationGroups;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

/**
 * DTO for updating basic employee information.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BasicInfoDTO {

    private String firstName;
    private String middleName;
    private String lastName;

    private Integer genderId;
    private String gender;

    @NotNull(groups = ValidationGroups.FullSave.class, message = "Date of birth is required")
    // @Past has no group (Default): checked on draft and full saves when a dob is given.
    @Past(message = "Date of birth must be in the past")
    private LocalDate dob;

    private Integer maritalStatusId;
    private String maritalStatus;

    private Integer religionId;
    private String religion;

    private Integer nationalityId;
    private String nationality;

    private Integer motherTongueId;
    private String motherTongue;

    private Integer recommendationId;
    private String recommendation;

    private Boolean isUser;
    private List<Integer> roleIds;

    private String photo;
    private String familyPhoto;
}
