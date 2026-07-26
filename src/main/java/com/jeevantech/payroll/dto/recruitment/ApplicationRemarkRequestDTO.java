package com.jeevantech.payroll.dto.recruitment;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class ApplicationRemarkRequestDTO {
    @NotBlank(message = "Remark text is required")
    private String remarkText;
    
    private String statusUpdatedTo;
}
