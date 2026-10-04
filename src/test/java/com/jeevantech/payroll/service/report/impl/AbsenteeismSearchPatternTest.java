package com.jeevantech.payroll.service.report.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AbsenteeismSearchPatternTest {

    @Test
    void emptyOrBlankSearchMeansNoFilter() {
        assertEquals("", AbsenteeismReportServiceImpl.toSearchPattern(null));
        assertEquals("", AbsenteeismReportServiceImpl.toSearchPattern("   "));
    }

    @Test
    void searchBecomesLowerCasedContainsPattern() {
        assertEquals("%emp1001%", AbsenteeismReportServiceImpl.toSearchPattern(" EMP1001 "));
    }
}
