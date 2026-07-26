package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContactResponse {
    private String addressType; // PERMANENT, CURRENT
    private Boolean isPrimary;
    private String mobileNo;
    private String resMobileNo;
    private String emailId;
    private String resEmailId;
    private String addressText;
    private String currentState;
    private String district;
    private String country;
    private Integer pincode;

    // ID fields for prefilling dropdowns
    private Integer currentStateGeoId;
    private Integer districtGeoId;
    private Integer countryGeoId;
}
