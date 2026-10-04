package com.jeevantech.payroll.service.attendance;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AttendanceDeviceSearchPatternTest {

    @Test
    void emptyOrBlankSearchMeansNoFilter() {
        assertEquals("", AttendanceDeviceService.toSearchPattern(null));
        assertEquals("", AttendanceDeviceService.toSearchPattern("  "));
    }

    @Test
    void searchBecomesLowerCasedContainsPattern() {
        assertEquals("%gate 2%", AttendanceDeviceService.toSearchPattern(" Gate 2 "));
    }
}
