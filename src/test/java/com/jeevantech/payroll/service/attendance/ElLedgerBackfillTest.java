package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import com.jeevantech.payroll.entity.tams.EmpElLedger;
import com.jeevantech.payroll.entity.tams.EmpElOpening;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.tams.EmpAttendMonthlySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpElEncashmentRepository;
import com.jeevantech.payroll.repository.tams.EmpElLedgerRepository;
import com.jeevantech.payroll.repository.tams.EmpElOpeningRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

@DisplayName("EL backfill from already-finalized attendance")
class ElLedgerBackfillTest {

    private EmpElLedgerRepository ledgerRepo;
    private EmpElOpeningRepository openingRepo;
    private EmpElEncashmentRepository encashRepo;
    private EmpAttendMonthlySummaryRepository summaryRepo;
    private ElLedgerService service;

    @BeforeEach
    void setUp() {
        ledgerRepo = mock(EmpElLedgerRepository.class);
        openingRepo = mock(EmpElOpeningRepository.class);
        encashRepo = mock(EmpElEncashmentRepository.class);
        summaryRepo = mock(EmpAttendMonthlySummaryRepository.class);
        when(ledgerRepo.findAllForEmployees(anyCollection())).thenReturn(new ArrayList<>());
        when(encashRepo.findLiveForEmployees(anyCollection())).thenReturn(List.of());
        when(openingRepo.findByEmployee_EmpNoIn(anyCollection())).thenReturn(List.of());
        when(summaryRepo.findFinalizedByYearAndMonth(anyInt(), anyInt())).thenReturn(List.of());
        service = new ElLedgerService(ledgerRepo, openingRepo, encashRepo, summaryRepo);
    }

    private static EmpMaster emp(String empNo) {
        return EmpMaster.builder().empNo(empNo).build();
    }

    private static EmpAttendMonthlySummary summary(String empNo, int year, int month, String present) {
        return EmpAttendMonthlySummary.builder()
                .monthlySummaryId((long) (year * 100 + month))
                .employee(emp(empNo)).summaryYear(year).summaryMonth(month)
                .presentDays(new BigDecimal(present)).status("FINALIZED").build();
    }

    private static EmpElOpening opening(String empNo, String asOf, String worked, String remaining, String balance) {
        return EmpElOpening.builder().employee(emp(empNo)).asOfMonth(asOf)
                .openingWorkedDays(new BigDecimal(worked)).openingRemainingDays(new BigDecimal(remaining))
                .openingElBalance(new BigDecimal(balance)).build();
    }

    @SuppressWarnings("unchecked")
    private List<EmpElLedger> savedRows() {
        ArgumentCaptor<List<EmpElLedger>> captor = ArgumentCaptor.forClass(List.class);
        verify(ledgerRepo).saveAll(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("Sep, Oct and Nov chain in order off the August opening")
    void chainsThreeMonthsOffTheOpening() {
        when(openingRepo.findByEmployee_EmpNoIn(anyCollection()))
                .thenReturn(List.of(opening("E1", "2026-08", "300", "5", "4")));
        when(summaryRepo.findFinalizedByYearAndMonth(2026, 9)).thenReturn(List.of(summary("E1", 2026, 9, "26")));
        when(summaryRepo.findFinalizedByYearAndMonth(2026, 10)).thenReturn(List.of(summary("E1", 2026, 10, "27")));
        when(summaryRepo.findFinalizedByYearAndMonth(2026, 11)).thenReturn(List.of(summary("E1", 2026, 11, "25")));

        ElLedgerService.BackfillResult r = service.backfill(YearMonth.of(2026, 9), YearMonth.of(2026, 11));

        assertEquals(3, r.months());
        assertEquals(3, r.summaries());
        assertEquals(1, r.employees());
        assertEquals(0, r.employeesWithoutOpening());
        assertTrue(r.emptyMonths().isEmpty());

        List<EmpElLedger> rows = savedRows();
        assertEquals(3, rows.size());
        // Sep: 5 + 26 = 31 -> 1 EL, carry 11 | Oct: 11 + 27 = 38 -> 1 EL, carry 18 | Nov: 18 + 25 = 43 -> 2 EL, carry 3
        assertEquals(0, new BigDecimal("11").compareTo(rows.get(0).getClosingRemainingDays()));
        assertEquals(0, new BigDecimal("18").compareTo(rows.get(1).getClosingRemainingDays()));
        assertEquals(0, new BigDecimal("3").compareTo(rows.get(2).getClosingRemainingDays()));
        assertEquals(0, new BigDecimal("8").compareTo(rows.get(2).getClosingBalance()));      // 4 + 1 + 1 + 2
        assertEquals(0, new BigDecimal("378").compareTo(rows.get(2).getClosingCumWorkedDays())); // 300 + 26 + 27 + 25
        assertEquals(2026 * 12 + 9, rows.get(0).monthIndex());
        assertEquals(2026 * 12 + 11, rows.get(2).monthIndex());
    }

    @Test
    @DisplayName("months up to the cut-over are skipped, the rest are posted")
    void skipsMonthsUpToTheCutover() {
        when(openingRepo.findByEmployee_EmpNoIn(anyCollection()))
                .thenReturn(List.of(opening("E1", "2026-09", "300", "0", "10")));
        when(summaryRepo.findFinalizedByYearAndMonth(2026, 9)).thenReturn(List.of(summary("E1", 2026, 9, "26")));
        when(summaryRepo.findFinalizedByYearAndMonth(2026, 10)).thenReturn(List.of(summary("E1", 2026, 10, "20")));

        service.backfill(YearMonth.of(2026, 9), YearMonth.of(2026, 10));

        List<EmpElLedger> rows = savedRows();
        assertEquals(1, rows.size(), "September belongs to the old system");
        assertEquals(10, rows.get(0).getLedgerMonth());
        assertEquals(0, new BigDecimal("11").compareTo(rows.get(0).getClosingBalance()));   // 10 + floor(20/20)
    }

    @Test
    @DisplayName("an employee with no opening is posted from zero and reported")
    void reportsEmployeesWithoutAnOpening() {
        when(summaryRepo.findFinalizedByYearAndMonth(2026, 9))
                .thenReturn(List.of(summary("E1", 2026, 9, "26"), summary("E2", 2026, 9, "26")));
        when(openingRepo.findByEmployee_EmpNoIn(anyCollection()))
                .thenReturn(List.of(opening("E1", "2026-08", "300", "0", "5")));

        ElLedgerService.BackfillResult r = service.backfill(YearMonth.of(2026, 9), YearMonth.of(2026, 9));

        assertEquals(2, r.employees());
        assertEquals(1, r.employeesWithoutOpening());
    }

    @Test
    @DisplayName("a month with no finalized attendance is reported, not an error")
    void reportsEmptyMonths() {
        when(summaryRepo.findFinalizedByYearAndMonth(2026, 9)).thenReturn(List.of(summary("E1", 2026, 9, "26")));

        ElLedgerService.BackfillResult r = service.backfill(YearMonth.of(2026, 9), YearMonth.of(2026, 10));

        assertEquals(List.of("2026-10"), r.emptyMonths());
        assertEquals(1, r.summaries());
    }

    @Test
    @DisplayName("nothing finalized anywhere: no writes")
    void nothingToDo() {
        ElLedgerService.BackfillResult r = service.backfill(YearMonth.of(2026, 9), YearMonth.of(2026, 9));
        assertEquals(0, r.employees());
        verify(ledgerRepo, never()).saveAll(any());
    }

    @Test
    @DisplayName("a reversed range and an over-long range are rejected")
    void rejectsBadRanges() {
        assertThrows(ValidationException.class,
                () -> service.backfill(YearMonth.of(2026, 11), YearMonth.of(2026, 9)));
        assertThrows(ValidationException.class,
                () -> service.backfill(YearMonth.of(2020, 1), YearMonth.of(2026, 12)));
    }

    @Test
    @DisplayName("payMonthOf inverts monthIndex, including December")
    void monthIndexRoundTrips() {
        for (String ym : List.of("2026-01", "2026-09", "2026-12", "2027-01")) {
            assertEquals(ym, ElLedgerService.payMonthOf(ElLedgerService.monthIndex(ym)));
        }
    }
}
