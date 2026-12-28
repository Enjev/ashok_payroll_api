package com.jeevantech.payroll.dto.response.tams;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.ZonedDateTime;

/** One person being copied from one machine to another, for the control page. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PersonCopyRow {
    private Long copyId;
    private String pin;
    private String personName;
    private Long fromDeviceId;
    private String fromName;
    private Long toDeviceId;
    private String toName;
    private boolean copyAdmin;
    /** READING, WAITING, SENDING, DONE or FAILED. */
    private String state;
    private Integer fingerprintsSent;
    /** Why fingerprints were not copied, when they were not. */
    private String fingerprintsNote;
    private Integer facesSent;
    /** Why faces were not copied, when they were not. */
    private String facesNote;
    private String problem;
    private String createdBy;
    private ZonedDateTime createdAt;
    private ZonedDateTime releasedAt;
}
