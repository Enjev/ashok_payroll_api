package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Copy people, with every detail and fingerprint, from one machine to others")
public class PeopleCopyRequest {

    @NotNull(message = "Choose the machine to copy from")
    private Long fromDeviceId;

    @NotEmpty(message = "Choose at least one machine to copy to")
    @Size(max = 30, message = "At most 30 machines at a time")
    private List<Long> toDeviceIds;

    @NotEmpty(message = "Choose at least one person")
    @Size(max = 200, message = "At most 200 people at a time")
    private List<String> empNos;

    @Schema(description = "Give each person the same admin level on the target machines. Default true.")
    private Boolean copyAdmin;

    @Schema(description = "Read the fingerprints fresh from the source machine before copying. Default true.")
    private Boolean readFingerprints;
}
