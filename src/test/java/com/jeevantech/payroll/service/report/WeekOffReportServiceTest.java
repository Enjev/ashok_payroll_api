package com.jeevantech.payroll.service.report;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WeekOffReportServiceTest {

    @Test
    void parsesSingleAndMultipleDaysInWeekOrder() {
        assertEquals(List.of("SUNDAY"), WeekOffReportService.parseDays("Sunday"));
        assertEquals(List.of("SATURDAY", "SUNDAY"), WeekOffReportService.parseDays("SUNDAY, saturday"));
    }

    @Test
    void blankOrUnknownMeansNotAssigned() {
        assertEquals(List.of(), WeekOffReportService.parseDays(null));
        assertEquals(List.of(), WeekOffReportService.parseDays("  "));
        assertEquals(List.of(), WeekOffReportService.parseDays("Holiday"));
    }
}
