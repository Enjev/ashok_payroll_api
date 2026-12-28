package com.jeevantech.payroll.dto.request.tams;

import lombok.Data;

/** The address an administrator is accepting for a machine, as it was shown to them. */
@Data
public class MachineAddressRequest {
    private String ip;
}
