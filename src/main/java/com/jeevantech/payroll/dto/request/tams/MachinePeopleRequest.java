package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Employee numbers (the machine ID on the machine) to act on")
public class MachinePeopleRequest {

    @NotEmpty(message = "Choose at least one person")
    @Size(max = 500, message = "At most 500 people at a time")
    private List<String> empNos;
}
