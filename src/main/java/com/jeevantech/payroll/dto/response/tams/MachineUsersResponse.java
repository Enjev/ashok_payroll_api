package com.jeevantech.payroll.dto.response.tams;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.ZonedDateTime;
import java.util.List;

/** Who is on a machine, matched against payroll, and who in payroll is not on it. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MachineUsersResponse {
    /** When the machine last sent its whole list; null when it never has. */
    private ZonedDateTime lastReadAt;
    /** True while a request for the list is waiting for the machine. */
    private boolean readPending;
    /** What the machine said when the last request for its list failed, if it did. */
    private String lastReadProblem;
    private List<Row> users;
    private List<Missing> missing;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Row {
        private String pin;
        private String nameOnMachine;
        private Integer privilege;
        private boolean admin;
        private boolean hasCard;
        private boolean hasPassword;
        private int fingerprints;
        /** Faces kept for this person (a face is counted once, however many templates it has). */
        private int faces;
        /** Null when no employee has this number. */
        private String employeeName;
        private String employeeStatus;
        private String department;
        private String designation;
        private String branchName;
        /** What is waiting for the machine about this person: ADDING, REMOVING, READING_FINGERPRINTS, WRITING_FINGERPRINTS. */
        private String pending;
        private ZonedDateTime lastSeenAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Missing {
        private String empNo;
        private String empName;
        private String department;
        private String designation;
        private Integer branchId;
        private String branchName;
        private String pending;
    }
}
