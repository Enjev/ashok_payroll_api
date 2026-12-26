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
@Schema(description = "Copy people's fingerprints from one machine to others")
public class FingerprintCopyRequest {

    @NotNull(message = "Choose the machine to copy from")
    private Long fromDeviceId;

    @NotEmpty(message = "Choose at least one machine to copy to")
    @Size(max = 30, message = "At most 30 machines at a time")
    private List<Long> toDeviceIds;

    @NotEmpty(message = "Choose at least one person")
    @Size(max = 500, message = "At most 500 people at a time")
    private List<String> empNos;
}
