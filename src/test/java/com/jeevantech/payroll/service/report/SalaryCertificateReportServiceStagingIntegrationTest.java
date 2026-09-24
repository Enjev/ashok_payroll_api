package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.SalaryCertificateData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "SPRING_DATASOURCE_PASSWORD", matches = ".+",
        disabledReason = "Needs a live database; set SPRING_DATASOURCE_PASSWORD to enable.")
@DisplayName("Salary Certificate Report Service - Live Staging DB Integration Test")
class SalaryCertificateReportServiceStagingIntegrationTest {

    @Autowired
    private SalaryCertificateReportService salaryCertificateReportService;

    @Test
    @DisplayName("Employee 10187 - Live Staging DB variable-based statutory calculation")
    void testEmployee10187LiveStagingDatabase() {
        SalaryCertificateData data = salaryCertificateReportService.buildSalaryCertificateData("10187");

        assertNotNull(data);
        assertEquals("10187", data.getEmpNo());
        assertTrue(data.isWorker(), "Employee 10187 is a worker category");
        assertEquals("450", data.getTotalScale());
        assertEquals("11,700.0", data.getTotalEarnings());

        // Verify variable-based deduction amounts
        // ESI should be 83.0 (excluding WA 585.0 from the ESI base)
        assertEquals("ESI", data.getDeductionLines().get(0).getParticulars());
        assertEquals("83.0", data.getDeductionLines().get(0).getAmount());

        // PF should be 912.6 ((157.5 + 135.0) * 26 = 7,605.0 * 12%)
        assertEquals("PF", data.getDeductionLines().get(1).getParticulars());
        assertEquals("912.6", data.getDeductionLines().get(1).getAmount());

        assertEquals("995.6", data.getTotalDeductions());
        assertEquals("10,704.4", data.getNetPaid());

        // Also verify PDF generation works end-to-end
        byte[] pdf = salaryCertificateReportService.generateSalaryCertificatePdf("10187");
        assertNotNull(pdf);
        assertTrue(pdf.length > 0, "Generated PDF must not be empty");
    }
}
