package com.jeevantech.payroll.dto.system;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TodoItemResponseDTO {
    private Integer id;
    private String title;
    private String description;
    private Boolean isCompleted;
    private LocalDate todoDate;
}
