package com.jeevantech.payroll.dto.response.tams;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PeopleCopyResponse {
    private int people;
    private int machines;
    /** New copies started (one per person per target machine). */
    private int copies;
    /** Copies left alone because the same one is already waiting. */
    private int alreadyWaiting;
    /** People whose fingerprints the source machine was asked for. */
    private int fingerprintReads;
    /** The source machine was asked for its list again, to learn passwords not yet known. */
    private boolean listRead;
}
