package com.jeevantech.payroll.dto.request.tams;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttendanceDecideBulkRequest {

    /** List of decide IDs to bulk approve/reject */
    private List<Long> decideIds;

    /** Optional remarks applied to all decisions */
    private String adminRemarks;
}
