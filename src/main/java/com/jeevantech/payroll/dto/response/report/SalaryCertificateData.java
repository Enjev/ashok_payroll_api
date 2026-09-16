package com.jeevantech.payroll.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SalaryCertificateData {

    private String certificateDate;
    private String employeePrefix;
    private String employeeName;
    private String empNo;
    private String designation;
    private boolean worker;
    private String wageRateStatement;

    @Builder.Default
    private List<LineItem> earningsLines = new ArrayList<>();

    @Builder.Default
    private List<LineItem> deductionLines = new ArrayList<>();

    private String totalScale;
    private String totalEarnings;
    private String totalDeductions;
    private String netPaid;

    private String companyName;
    private String signatoryName;
    private String signatoryTitle;

    @Builder.Default
    private List<String> recipientAddressLines = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LineItem {
        private String particulars;
        private String scale;
        private String amount;
    }
}