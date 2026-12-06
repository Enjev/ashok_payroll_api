package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.response.salary.PayslipPrintPlan;
import com.jeevantech.payroll.entity.system.JobRun;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.system.JobRunRepository;
import com.jeevantech.payroll.service.salary.PayslipReportService.SheetPlan;
import com.jeevantech.payroll.service.storage.FileStorageService;
import com.jeevantech.payroll.service.system.JobRunService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("PayslipPrintExportService: laying slips out two to a sheet")
class PayslipPrintExportServiceTest {

    @Mock private PayslipPrintService printService;
    @Mock private PayslipPrintExportRunner runner;
    @Mock private JobRunService jobRunService;
    @Mock private JobRunRepository jobRunRepository;
    @Mock private FileStorageService fileStorageService;

    @InjectMocks
    private PayslipPrintExportService service;

    private static PayslipPrintPlan.Row row(long id, String empNo) {
        return new PayslipPrintPlan.Row(id, empNo, "n", "d", "Spinning", "Staff", "Own", BigDecimal.ONE,
                BigDecimal.TEN, BigDecimal.ONE, BigDecimal.TEN);
    }

    private static PayslipPrintFilter filter(Set<String> groups) {
        return new PayslipPrintFilter("2026-11", PayslipGrouping.DIVISION, null, null, null, null, null, null,
                null, groups);
    }

    @Test
    @DisplayName("two slips per sheet, an odd group leaves its last bottom half empty, and groups never share a sheet")
    void laysOutTwoPerSheetWithoutMixingGroups() {
        PayslipPrintPlan plan = new PayslipPrintPlan("2026-11", "November 2026", "DIVISION", "Division", 5, 0, List.of(
                new PayslipPrintPlan.Group("Spinning", 3, BigDecimal.TEN, List.of(row(1, "A1"), row(2, "A2"), row(3, "A3"))),
                new PayslipPrintPlan.Group("Weaving", 2, BigDecimal.TEN, List.of(row(4, "B1"), row(5, "B2")))));
        when(printService.plan(any())).thenReturn(plan);
        JobRun run = JobRun.builder().id(7L).status("RUNNING").startedAt(LocalDateTime.now()).build();
        when(jobRunService.startJobRun(eq("PAYSLIP_BULK_PDF"), anyString(), eq("MANUAL"), eq("1"))).thenReturn(run);

        service.start(filter(null), "1");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SheetPlan>> sheets = ArgumentCaptor.forClass(List.class);
        verify(runner).run(eq(7L), sheets.capture(), anyMap(), eq(5));
        List<SheetPlan> s = sheets.getValue();
        assertEquals(3, s.size());
        assertEquals(new SheetPlan("Division: Spinning", 1, 2, 1L, 2L), s.get(0));
        assertEquals(new SheetPlan("Division: Spinning", 2, 2, 3L, null), s.get(1));
        assertEquals(new SheetPlan("Division: Weaving", 1, 1, 4L, 5L), s.get(2));
    }

    @Test
    @DisplayName("nothing to print is refused before any job starts")
    void refusesAnEmptyRun() {
        when(printService.plan(any())).thenReturn(
                new PayslipPrintPlan("2026-11", "November 2026", "DIVISION", "Division", 0, 2, new ArrayList<>()));

        assertThrows(ValidationException.class, () -> service.start(filter(null), "1"));

        verify(jobRunService, never()).startJobRun(anyString(), anyString(), anyString(), anyString());
        verify(runner, never()).run(any(), any(), anyMap(), anyInt());
    }

    @Test
    @DisplayName("the job lock and file name say what is being printed")
    void periodAndFilename() {
        assertEquals("2026-11|DIVISION", PayslipPrintExportService.period(filter(null)));
        assertEquals("2026-11|DIVISION|Spinning", PayslipPrintExportService.period(filter(Set.of("Spinning"))));
        assertEquals("2026-11|DIVISION", PayslipPrintExportService.period(filter(Set.of("A", "B"))));

        assertEquals("Payslips_2026-11_by-division.pdf", PayslipPrintExportService.filename("2026-11|DIVISION"));
        assertEquals("Payslips_2026-11_by-salary-category_Hostel-A.pdf",
                PayslipPrintExportService.filename("2026-11|SALARY_CATEGORY|Hostel/A"));
    }
}
