package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.tams.AttendanceRegisterResponse;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.service.attendance.AttendanceRegisterService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * <h1>Attendance register — day-axis correctness and code mapping</h1>
 *
 * <p>The business requirement was explicit that the report must "correctly deliver for 28 days,
 * 29 days, 30 days and 31 days". That is what most of this class tests, because it is the one place
 * a month-length report traditionally goes wrong.</p>
 *
 * <p>The implementation builds the day axis by walking the requested range rather than by doing any
 * month arithmetic, so these tests are really asserting that no month-length special-casing has
 * crept in. February 2028 is included specifically because it is a leap February — the case a
 * hand-rolled "days in month" helper gets wrong.</p>
 *
 * <p><b>Requires a database.</b> Skipped unless {@code SPRING_DATASOURCE_PASSWORD} is set, so a
 * plain {@code mvn test} on a machine with no database still passes rather than erroring.</p>
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "SPRING_DATASOURCE_PASSWORD", matches = ".+",
        disabledReason = "Needs the staging database; set SPRING_DATASOURCE_PASSWORD to run.")
@DisplayName("Attendance register — day axis, codes and guards")
class AttendanceRegisterServiceTest {

    /** Has finalized August 2026 attendance on staging, so the codes below are real data. */
    private static final String EMP_WITH_DATA = "10063";

    /** Has two ANOMALY days in August 2026 (IN punch, no OUT) — real data, not a fixture. */
    private static final String EMP_WITH_ANOMALY = "ADMIN001";

    @Autowired private AttendanceRegisterService service;

    // ── The 28 / 29 / 30 / 31 day requirement ────────────────────────────────────────────────────

    @ParameterizedTest(name = "{0} has {1} days")
    @CsvSource({
            "2026-02, 28",   // ordinary February
            "2028-02, 29",   // LEAP February — the case month arithmetic gets wrong
            "2026-04, 30",
            "2026-08, 31",
            "2026-12, 31",
    })
    @DisplayName("a whole month produces exactly one column per calendar day")
    void monthLengthsAreExact(String month, int expectedDays) {
        YearMonth ym = YearMonth.parse(month);
        AttendanceRegisterResponse r = service.build(
                ym.atDay(1), ym.atEndOfMonth(), List.of(EMP_WITH_DATA));

        assertEquals(expectedDays, r.getDays().size(),
                month + " must produce " + expectedDays + " day columns");
        assertEquals(expectedDays, r.getDayLabels().size(), "dayLabels must align with days");
        assertEquals(expectedDays, r.getDayOfWeek().size(), "dayOfWeek must align with days");

        // The grid must be rectangular: every employee has a cell for every day, even days with no
        // attendance record. A renderer zips these positionally, so a ragged row would misalign the
        // whole month rather than just dropping one value.
        for (AttendanceRegisterResponse.EmployeeRow e : r.getEmployees()) {
            assertEquals(expectedDays, e.getCells().size(),
                    "employee " + e.getEmpNo() + " must have one cell per day");
        }

        // Days must be the consecutive calendar dates of the month, in order.
        assertEquals(ym.atDay(1), r.getDays().get(0));
        assertEquals(ym.atEndOfMonth(), r.getDays().get(expectedDays - 1));
        for (int i = 1; i < r.getDays().size(); i++) {
            assertEquals(r.getDays().get(i - 1).plusDays(1), r.getDays().get(i),
                    "day axis must be consecutive with no gaps or repeats");
        }
    }

    @Test
    @DisplayName("an arbitrary range spanning two months is honoured exactly")
    void arbitraryRangeIsHonoured() {
        AttendanceRegisterResponse r = service.build(
                LocalDate.of(2026, 7, 28), LocalDate.of(2026, 8, 3), List.of(EMP_WITH_DATA));
        assertEquals(7, r.getDays().size(), "28 Jul - 3 Aug inclusive is 7 days");
        assertEquals(LocalDate.of(2026, 7, 28), r.getDays().get(0));
        assertEquals(LocalDate.of(2026, 8, 3), r.getDays().get(6));
        // Not a whole month, so the label must be a range rather than a month name.
        assertTrue(r.getPeriodLabel().contains("to"),
                "a partial range must not be labelled as a month: " + r.getPeriodLabel());
    }

    @Test
    @DisplayName("a whole month is labelled by month name, not as a range")
    void wholeMonthLabel() {
        AttendanceRegisterResponse r = service.build(
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31), List.of(EMP_WITH_DATA));
        assertEquals("August 2026", r.getPeriodLabel());
    }

    // ── Codes and totals ────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("real August data yields recognised codes, and punch times on present days")
    void codesAndPunchTimes() {
        AttendanceRegisterResponse r = service.build(
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31), List.of(EMP_WITH_DATA));

        assertEquals(1, r.getEmployees().size());
        AttendanceRegisterResponse.EmployeeRow e = r.getEmployees().get(0);

        // Every code must be one the legend explains. An unexplained code on a statutory-adjacent
        // report is worse than a blank, because the reader will guess.
        for (AttendanceRegisterResponse.DayCell c : e.getCells()) {
            assertTrue(r.getLegend().containsKey(c.getCode()),
                    "code '" + c.getCode() + "' on " + c.getDate() + " is not in the legend");
        }

        long present = e.getCells().stream().filter(c -> "P".equals(c.getCode())).count();
        assertTrue(present > 0, "this employee is known to have present days in August 2026");

        // A present day must carry the first IN and last OUT — the whole point of the report.
        AttendanceRegisterResponse.DayCell aPresentDay = e.getCells().stream()
                .filter(c -> "P".equals(c.getCode()))
                .findFirst().orElseThrow();
        assertFalse(aPresentDay.getInTime().isBlank(),
                "a present day must report a first IN time");
        assertFalse(aPresentDay.getOutTime().isBlank(),
                "a present day must report a last OUT time");
        // 12-hour with a meridiem: the register is read on the floor, where "14:00" is not.
        assertTrue(aPresentDay.getInTime().matches("\\d{2}:\\d{2} (AM|PM)"),
                "IN time must be hh:mm AM/PM, got " + aPresentDay.getInTime());
    }

    @Test
    @DisplayName("attendedDays counts service rendered only — never week offs or holidays")
    void attendedDaysExcludesNonWorkingDays() {
        AttendanceRegisterResponse r = service.build(
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31), List.of(EMP_WITH_DATA));
        AttendanceRegisterResponse.EmployeeRow e = r.getEmployees().get(0);

        // This is the bug this assertion exists to prevent recurring: an earlier version added week
        // offs and holidays and called the total "payable days", producing 20 for this employee
        // while the payslip paid 16. Whether a week off is paid depends on salary type, which
        // attendance data cannot see — so the register must not fold it into a single figure.
        BigDecimal expected = e.getPresentDays()
                .add(e.getHalfDays().multiply(new BigDecimal("0.5")))
                .add(e.getHolidayWorkedDays())
                .add(e.getOnDutyDays());
        assertEquals(0, expected.compareTo(e.getAttendedDays()),
                "attendedDays must be present + half/2 + holidayWorked + onDuty and nothing else");

        assertTrue(e.getWeekOffDays().compareTo(BigDecimal.ZERO) > 0,
                "August 2026 is known to contain week offs for this employee");
        assertTrue(e.getAttendedDays().compareTo(
                        e.getAttendedDays().add(e.getWeekOffDays())) < 0,
                "week offs must not already be inside attendedDays");

        // Every day in the window must be accounted for by exactly one bucket.
        BigDecimal accounted = e.getPresentDays().add(e.getHalfDays()).add(e.getAbsentDays())
                .add(e.getWeekOffDays()).add(e.getHolidayDays()).add(e.getHolidayWorkedDays())
                .add(e.getLeaveDays()).add(e.getOnDutyDays()).add(e.getNoRecordDays());
        assertEquals(0, new BigDecimal(r.getDays().size()).compareTo(accounted),
                "the day buckets must sum to the number of days in the window");
    }

    @Test
    @DisplayName("an employee with no attendance still gets a row, marked no-record not absent")
    void missingEmployeeStillAppears() {
        // A deliberately non-existent employee number. It must come back as a row of dashes rather
        // than vanishing, because "no data" and "not included in the report" must not look alike.
        String ghost = "ZZ-NO-SUCH-EMP";
        AttendanceRegisterResponse r = service.build(
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31), List.of(ghost));

        assertEquals(1, r.getEmployees().size(), "the requested employee must still produce a row");
        AttendanceRegisterResponse.EmployeeRow e = r.getEmployees().get(0);
        assertEquals(ghost, e.getEmpNo());
        assertEquals(31, e.getCells().size());
        assertTrue(e.getCells().stream().allMatch(AttendanceRegisterResponse.DayCell::isNoRecord),
                "every day must be flagged noRecord");
        assertTrue(e.getCells().stream().allMatch(c -> "-".equals(c.getCode())),
                "no-record days must read '-', never 'A' — they were not judged absent");
        assertEquals(0, BigDecimal.ZERO.compareTo(e.getAbsentDays()),
                "an unprocessed day must NOT be counted as absent");
        assertTrue(r.getEmployeesWithNoData().contains(ghost),
                "the caller must be told which employees had no data");
    }

    @Test
    @DisplayName("ANOMALY days get their own code, legend entry and bucket")
    void anomalyIsSurfacedNotSwallowed() {
        // Regression guard. ANOMALY was initially absent from the legend, so it rendered as the raw
        // string "ANOMALY" with no colour and a blank remark — on the one report whose job is to
        // explain why someone was not paid. Consolidation counts an anomaly as absent-with-LOP and
        // the salary engine refuses to pay the employee at all, so it cannot be a silent code.
        AttendanceRegisterResponse r = service.build(
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31), List.of(EMP_WITH_ANOMALY));
        AttendanceRegisterResponse.EmployeeRow e = r.getEmployees().get(0);

        List<AttendanceRegisterResponse.DayCell> anomalies = e.getCells().stream()
                .filter(c -> "AN".equals(c.getCode()))
                .toList();

        // Asserted as "at least one", NOT an exact count.
        //
        // This originally asserted exactly 2, which was the number of anomaly days ADMIN001 had on
        // staging the day the test was written. Attendance reprocessing by other work later moved it
        // to 4 and the test went red without anything being broken. Pinning a mutable count from a
        // SHARED database makes the test a tripwire for other people's data, not a check on this
        // code. What this test actually needs to prove is that an anomaly is surfaced rather than
        // swallowed, and the assertions below do that independently of how many there are.
        assertFalse(anomalies.isEmpty(),
                "ADMIN001 is expected to have at least one ANOMALY day in August 2026 "
                + "(an IN punch with no OUT). If this fails, check the fixture employee's data.");
        assertEquals(0, new BigDecimal(anomalies.size()).compareTo(e.getAnomalyDays()),
                "every AN cell must be counted in the anomaly bucket, and nothing else");

        // Must be explained, and must NOT be mistaken for an ordinary absence.
        assertTrue(r.getLegend().containsKey("AN"), "AN must appear in the legend");
        assertTrue(r.getLegend().get("AN").toLowerCase().contains("anomaly"));
        assertFalse(e.getCells().stream().anyMatch(c -> "ANOMALY".equals(c.getCode())),
                "the raw engine status must not leak through as a display code");

        // An anomaly is not service rendered, so it must not inflate attendedDays.
        BigDecimal expected = e.getPresentDays()
                .add(e.getHalfDays().multiply(new BigDecimal("0.5")))
                .add(e.getHolidayWorkedDays())
                .add(e.getOnDutyDays());
        assertEquals(0, expected.compareTo(e.getAttendedDays()),
                "an anomaly day must not count as an attended day");

        // The buckets must still account for every day once anomalies exist.
        BigDecimal accounted = e.getPresentDays().add(e.getHalfDays()).add(e.getAbsentDays())
                .add(e.getWeekOffDays()).add(e.getHolidayDays()).add(e.getHolidayWorkedDays())
                .add(e.getLeaveDays()).add(e.getOnDutyDays()).add(e.getAnomalyDays())
                .add(e.getNoRecordDays());
        assertEquals(0, new BigDecimal(r.getDays().size()).compareTo(accounted),
                "day buckets must sum to the window length even with anomalies present");
    }

    @Test
    @DisplayName("every code produced across the WHOLE company is explained by the legend")
    void noUnexplainedCodesAnywhere() {
        // The per-employee version of this check passed only because employee 10063 happens to have
        // no anomalies. Sweeping every employee is what actually catches a new engine status.
        AttendanceRegisterResponse r = service.build(
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31), null);
        assertFalse(r.getEmployees().isEmpty(), "the whole-company register must return rows");

        java.util.Set<String> unexplained = r.getEmployees().stream()
                .flatMap(e -> e.getCells().stream())
                .map(AttendanceRegisterResponse.DayCell::getCode)
                .filter(c -> !r.getLegend().containsKey(c))
                .collect(java.util.stream.Collectors.toSet());
        assertTrue(unexplained.isEmpty(),
                "these attendance statuses have no legend entry and would print unexplained: "
                + unexplained);
    }

    // ── Guards ──────────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("an inverted range is rejected rather than returning an empty grid")
    void invertedRangeRejected() {
        ValidationException ex = assertThrows(ValidationException.class, () -> service.build(
                LocalDate.of(2026, 8, 31), LocalDate.of(2026, 8, 1), List.of(EMP_WITH_DATA)));
        assertTrue(ex.getMessage().toLowerCase().contains("before"), ex.getMessage());
    }

    @Test
    @DisplayName("a range beyond the cap is refused, so a mistyped year cannot scan a decade")
    void oversizedRangeRejected() {
        ValidationException ex = assertThrows(ValidationException.class, () -> service.build(
                LocalDate.of(2020, 1, 1), LocalDate.of(2026, 12, 31), List.of(EMP_WITH_DATA)));
        assertTrue(ex.getMessage().contains("366"), ex.getMessage());
    }

    @Test
    @DisplayName("exactly 366 days is allowed — the cap is inclusive")
    void capIsInclusive() {
        // 2028 is a leap year: 1 Jan to 31 Dec inclusive is 366 days, which must NOT be rejected.
        assertDoesNotThrow(() -> service.build(
                LocalDate.of(2028, 1, 1), LocalDate.of(2028, 12, 31), List.of(EMP_WITH_DATA)));
    }

    @Test
    @DisplayName("null dates are refused with a clear message")
    void nullDatesRejected() {
        assertThrows(ValidationException.class,
                () -> service.build(null, LocalDate.of(2026, 8, 31), List.of(EMP_WITH_DATA)));
        assertThrows(ValidationException.class,
                () -> service.build(LocalDate.of(2026, 8, 1), null, List.of(EMP_WITH_DATA)));
    }
}
