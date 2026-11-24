package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.tams.EmpElLedger;
import com.jeevantech.payroll.entity.tams.EmpElOpening;
import com.jeevantech.payroll.exception.ValidationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The EL chain maths: accrual, carry, the 240-day unlock, grants and the negative-balance guard. */
class ElLedgerRecomputeTest {

    private static BigDecimal d(String v) { return new BigDecimal(v); }

    private static EmpElOpening opening(String worked, String remaining, String balance) {
        return EmpElOpening.builder().asOfMonth("2026-08")
                .openingWorkedDays(d(worked)).openingRemainingDays(d(remaining)).openingElBalance(d(balance)).build();
    }

    private static EmpElLedger row(int year, int month, String worked) {
        return EmpElLedger.builder().ledgerYear(year).ledgerMonth(month).monthWorkedDays(d(worked)).build();
    }

    private static int idx(int year, int month) { return year * 12 + month; }

    @Test
    void accruesOnePerTwentyAndCarriesRemainder() {
        List<EmpElLedger> rows = new ArrayList<>(List.of(row(2026, 9, "26"), row(2026, 10, "27")));
        ElLedgerService.recompute(opening("300", "5", "4"), rows, Map.of());

        // Sept: pool 5 + 26 = 31 -> 1 EL, carry 11
        assertEquals(0, d("1").compareTo(rows.get(0).getEarnedElDays()));
        assertEquals(0, d("11").compareTo(rows.get(0).getClosingRemainingDays()));
        assertEquals(0, d("5").compareTo(rows.get(0).getClosingBalance()));
        // Oct: pool 11 + 27 = 38 -> 1 EL, carry 18; chains off September
        assertEquals(0, d("11").compareTo(rows.get(1).getOpeningRemainingDays()));
        assertEquals(0, d("18").compareTo(rows.get(1).getClosingRemainingDays()));
        assertEquals(0, d("6").compareTo(rows.get(1).getClosingBalance()));
        assertEquals(0, d("353").compareTo(rows.get(1).getClosingCumWorkedDays()));
    }

    @Test
    void crossingTwoFortyUnlocksEverythingEarnedAtOnce() {
        // Joined after the cut-over: no opening. 230 days is not eligible, 245 is.
        List<EmpElLedger> rows = new ArrayList<>(List.of(row(2026, 9, "115"), row(2026, 10, "115"), row(2026, 11, "15")));
        ElLedgerService.recompute(null, rows, Map.of());

        assertFalse(rows.get(0).getIsEligible());
        assertFalse(rows.get(1).getIsEligible());           // 230 < 240
        assertTrue(rows.get(2).getIsEligible());             // 245 >= 240
        assertTrue(rows.get(2).getBecameEligible());
        assertFalse(rows.get(1).getBecameEligible());
        // EL was accruing the whole time: floor(245 / 20) = 12 in total
        assertEquals(0, d("12").compareTo(rows.get(2).getClosingBalance()));
    }

    @Test
    void alreadyEligibleOpeningNeverReportsBecameEligible() {
        List<EmpElLedger> rows = new ArrayList<>(List.of(row(2026, 9, "20")));
        ElLedgerService.recompute(opening("500", "0", "10"), rows, Map.of());
        assertTrue(rows.get(0).getIsEligible());
        assertFalse(rows.get(0).getBecameEligible());
    }

    @Test
    void grantReducesBalanceInItsMonthAndCarriesForward() {
        List<EmpElLedger> rows = new ArrayList<>(List.of(row(2026, 9, "20"), row(2026, 10, "20")));
        ElLedgerService.recompute(opening("300", "0", "10"), rows, Map.of(idx(2026, 9), d("6")));

        assertEquals(0, d("6").compareTo(rows.get(0).getEncashedDays()));
        assertEquals(0, d("5").compareTo(rows.get(0).getClosingBalance()));   // 10 + 1 - 6
        assertEquals(0, d("6").compareTo(rows.get(1).getClosingBalance()));   // + 1 in October
    }

    @Test
    void rejectsAGrantThatWouldOverdrawTheBalance() {
        List<EmpElLedger> rows = new ArrayList<>(List.of(row(2026, 9, "20")));
        assertThrows(ValidationException.class,
                () -> ElLedgerService.recompute(opening("300", "0", "2"), rows, Map.of(idx(2026, 9), d("4"))));
    }

    @Test
    void lowerOpeningBalanceIsRejectedWhenLaterGrantsDependOnIt() {
        List<EmpElLedger> rows = new ArrayList<>(List.of(row(2026, 9, "20")));
        Map<Integer, BigDecimal> grants = Map.of(idx(2026, 9), d("8"));
        ElLedgerService.recompute(opening("300", "0", "9"), rows, grants);                  // fine: 9 + 1 - 8
        assertThrows(ValidationException.class,
                () -> ElLedgerService.recompute(opening("300", "0", "5"), rows, grants));   // 5 + 1 - 8 < 0
    }

    @Test
    void monthIndexParsesAndRejectsBadInput() {
        assertEquals(2026 * 12 + 8, ElLedgerService.monthIndex("2026-08"));
        assertThrows(ValidationException.class, () -> ElLedgerService.monthIndex("Aug-2026"));
    }
}
