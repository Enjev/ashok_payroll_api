package com.jeevantech.payroll.dto.request.employee;

import lombok.Data;
import java.math.BigDecimal;
import java.util.List;

@Data
public class WorkerPromotionRequestDTO {
    private String empNo;
    private Integer proposedGradeId;
    private String proposedSkill;
    private List<Integer> additionalWorkGradeIds;
    private BigDecimal incrementSalary;
    private String supervisorNotes;
}
