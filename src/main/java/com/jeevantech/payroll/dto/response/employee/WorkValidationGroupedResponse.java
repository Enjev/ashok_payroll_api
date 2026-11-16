package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** The Work Validation Report as Division > Department > Shift > employees, with totals at every level. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkValidationGroupedResponse {

    private Stats summary;
    private List<Group> groups;

    /** How the people in a group were validated, and how the ones who worked performed. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Stats {
        private int total;
        /** Present and on a machine or task team. */
        private int worked;
        private int presentNoAssignment;
        private int assignedAbsent;
        private int absent;
        private int better;
        private int good;
        private int bad;
    }

    /** One node. Divisions and departments carry {@code children}; shifts carry the {@code rows}. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Group {
        private String key;
        /** DIVISION, DEPARTMENT or SHIFT. */
        private String level;
        private String label;
        private Stats stats;
        private List<Group> children;
        private List<WorkValidationResponse> rows;
    }
}
