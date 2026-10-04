package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.response.tams.ShiftInferenceComparisonResponse;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * <h1>The shadow comparison report</h1>
 *
 * <p>This report is the evidence the cutover decision rests on, so its arithmetic matters as much
 * as the matcher's. The rows below are shaped exactly like the repository projection — a change to
 * that query's column order has to break these tests, which is the point of building them from
 * positional arrays rather than from a helper that hides the order.
 */
@DisplayName("Shift inference — the shadow comparison report")
class ShiftInferenceComparisonServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 14);

    private static final MasterShift DS = MasterShift.builder()
            .shiftId(1).shiftCode("ds").shiftName("Shift-1")
            .startTime(LocalTime.of(6, 0)).endTime(LocalTime.of(14, 0)).isNextDay(false)
            .graceInTime(LocalTime.of(6, 5)).graceOutTime(LocalTime.of(13, 55))
            .workDurationMins(480).breakDurationMins(0).isActive(true).build();

    private static final MasterShift HS = MasterShift.builder()
            .shiftId(4).shiftCode("HS").shiftName("Shift-2")
            .startTime(LocalTime.of(14, 0)).endTime(LocalTime.of(22, 0)).isNextDay(false)
            .graceInTime(LocalTime.of(14, 5)).graceOutTime(LocalTime.of(21, 55))
            .workDurationMins(480).breakDurationMins(0).isActive(true).build();

    private static final MasterShift G1 = MasterShift.builder()
            .shiftId(2).shiftCode("g1").shiftName("General-1")
            .startTime(LocalTime.of(8, 30)).endTime(LocalTime.of(17, 30)).isNextDay(false)
            .graceInTime(LocalTime.of(8, 35)).graceOutTime(LocalTime.of(17, 25))
            .workDurationMins(510).breakDurationMins(30).isActive(true).build();

    private EmpAttendDailySummaryRepository repo;
    private ActiveShiftProvider provider;
    private ShiftInferenceComparisonService service;

    @BeforeEach
    void setUp() {
        repo = mock(EmpAttendDailySummaryRepository.class);
        provider = mock(ActiveShiftProvider.class);
        when(provider.activeShifts()).thenReturn(List.of(DS, G1, HS));
        service = new ShiftInferenceComparisonService(repo, new ShiftInferenceService(), provider);
    }

    /**
     * One row of {@code findPunchedDaysForShiftComparison}, in its exact column order:
     * empNo, attendDate, status, firstIn, lastOut, permissionMins, onDutyMins, shiftId,
     * workDurationMins, breakDurationMins, graceInTime, graceOutTime, isNextDay,
     * isLateEntry, isEarlyExit, overtimeMins, rosteredShiftId.
     */
    private static Object[] row(String empNo, String status, String in, String out,
                                MasterShift measuredBy, boolean late, boolean early) {
        return new Object[]{
                empNo, DAY, status,
                in != null ? LocalTime.parse(in) : null,
                out != null ? LocalTime.parse(out) : null,
                0, 0,
                measuredBy.getShiftId(), measuredBy.getWorkDurationMins(),
                measuredBy.getBreakDurationMins(), measuredBy.getGraceInTime(),
                measuredBy.getGraceOutTime(), measuredBy.getIsNextDay(),
                late, early, 0, measuredBy.getShiftId()
        };
    }

    private ShiftInferenceComparisonResponse run(List<Object[]> rows) {
        when(repo.findPunchedDaysForShiftComparison(any(), any())).thenReturn(rows);
        return service.compare(DAY, DAY);
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("a day whose punches match the shift that measured it counts as agreement")
    void agreementIsCounted() {
        var r = run(List.<Object[]>of(row("10063", "PRESENT", "05:52", "14:20", DS, false, false)));

        assertEquals(1, r.getDaysExamined());
        assertEquals(1, r.getDaysAgreed());
        assertEquals(0, r.getDaysDiverged());
        assertTrue(r.getTopMovements().isEmpty());
        assertTrue(r.getSamples().isEmpty());
    }

    @Test
    @DisplayName("a shift swap is reported with its expected-minute movement and projected verdict")
    void divergenceIsReported() {
        // Rostered and measured on Shift-1, but the punches are plainly the afternoon shift. This
        // is the case that fills the correction grid today: measured against Shift-1 the day looks
        // 8 hours late; measured against Shift-2 it is an ordinary present day.
        var r = run(List.<Object[]>of(row("10089", "ANOMALY", "14:03", "22:06", DS, true, false)));

        assertEquals(1, r.getDaysExamined());
        assertEquals(1, r.getDaysDiverged());
        assertEquals(0, r.getDaysAgreed());

        // Shift-1 and Shift-2 are both 480 minutes, so this particular swap costs nothing.
        assertEquals(1, r.getExpectedMinsUnchanged());
        assertEquals(0, r.getExpectedMinsNetDelta());

        // The flag it removes is the whole point.
        assertEquals(1, r.getLateInNow());
        assertEquals(0, r.getLateInAfter(), "14:03 is inside Shift-2's grace in of 14:05");

        assertEquals(1, r.getStatusWouldChange());
        var sample = r.getSamples().get(0);
        assertEquals("ds", sample.getMeasuredByShift());
        assertEquals("HS", sample.getInferredShift());
        assertEquals("ANOMALY", sample.getStatusStored());
        assertEquals("PRESENT", sample.getStatusProjected());
        assertEquals(480, sample.getExpectedMinsBefore());
        assertEquals(480, sample.getExpectedMinsAfter());
    }

    @Test
    @DisplayName("a swap onto a longer shift is reported as an increase in expected minutes")
    void expectedMinutesMovementIsSigned() {
        // Measured on Shift-1 (480) but the punches are General-1 (510) — a real pay movement,
        // because expected minutes is the denominator for the ratio and for overtime.
        var r = run(List.<Object[]>of(row("10115", "PRESENT", "08:32", "17:28", DS, true, false)));

        assertEquals(1, r.getDaysDiverged());
        assertEquals(1, r.getExpectedMinsIncreased());
        assertEquals(30, r.getExpectedMinsNetDelta(), "480 -> 510");

        var move = r.getTopMovements().get(0);
        assertEquals("ds", move.getFromShift());
        assertEquals("g1", move.getToShift());
        assertEquals(1, move.getDays());
        assertEquals(30, move.getExpectedMinsDelta());
    }

    @Test
    @DisplayName("punches no shift explains are counted as implausible, not quietly matched")
    void implausibleDaysAreCounted() {
        var r = run(List.<Object[]>of(row("10159", "ANOMALY", "03:00", "04:00", DS, false, false)));

        assertEquals(1, r.getDaysExamined());
        assertEquals(1, r.getDaysImplausible());
        assertEquals(180, r.getImplausibleScoreMins());
    }

    @Test
    @DisplayName("leave-affected days are excluded from the status projection rather than guessed")
    void leaveDaysAreSkippedNotGuessed() {
        // A part-leave day credits half a shift, and the stored row does not record which half,
        // so any projected status would be invented.
        var r = run(List.<Object[]>of(row("10187", "HALF_DAY_LEAVE", "14:03", "22:06", DS, false, false)));

        assertEquals(1, r.getDaysDiverged());
        assertEquals(1, r.getStatusProjectionSkipped());
        assertEquals(0, r.getStatusWouldChange());
        assertNull(r.getSamples().get(0).getStatusProjected());
    }

    @Test
    @DisplayName("movements are ranked by how many days they affect")
    void movementsAreRankedByVolume() {
        var r = run(List.<Object[]>of(
                row("a", "PRESENT", "08:32", "17:28", DS, false, false),   // ds -> g1
                row("b", "PRESENT", "08:33", "17:27", DS, false, false),   // ds -> g1
                row("c", "ANOMALY", "14:03", "22:06", DS, false, false))); // ds -> HS

        assertEquals(3, r.getDaysDiverged());
        assertEquals(2, r.getTopMovements().size());
        assertEquals("g1", r.getTopMovements().get(0).getToShift());
        assertEquals(2, r.getTopMovements().get(0).getDays());
        assertEquals("HS", r.getTopMovements().get(1).getToShift());
    }

    @Test
    @DisplayName("an empty range reports zeroes and still states its caveats")
    void emptyRangeIsSafe() {
        var r = run(List.<Object[]>of());

        assertEquals(0, r.getDaysExamined());
        assertEquals(0, r.getDaysDiverged());
        assertFalse(r.getCaveats().isEmpty(), "the limits of the projection are always stated");
    }

    @Test
    @DisplayName("the report writes nothing")
    void reportIsReadOnly() {
        run(List.<Object[]>of(row("10063", "PRESENT", "05:52", "14:20", DS, false, false)));

        verify(repo, times(1)).findPunchedDaysForShiftComparison(any(), any());
        verifyNoMoreInteractions(repo);
    }
}
