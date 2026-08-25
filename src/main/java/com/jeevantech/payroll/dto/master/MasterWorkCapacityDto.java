package com.jeevantech.payroll.dto.master;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MasterWorkCapacityDto {

    private Integer capacityId;

    @NotBlank(message = "Capacity name is required")
    @Size(max = 100, message = "Capacity name must not exceed 100 characters")
    private String capacityName;

    @Size(max = 500, message = "Description must not exceed 500 characters")
    private String description;

    private Integer isActive;
    
    private Integer machineCount;
    
    private String createdBy;
    private LocalDateTime createdAt;
    private String updatedBy;
    private LocalDateTime updatedAt;
}
