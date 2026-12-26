package com.jeevantech.payroll.dto.response.tams;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FingerprintCopyResponse {
    private int machines;
    private int people;
    private int usersQueued;
    private int fingerprintsQueued;
    /** Employees left out because no fingerprint has been read from the source machine for them yet. */
    private List<String> withoutFingerprints;
}
