package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.master.MasterShift;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * <h1>Matching a day's punches to a shift</h1>
 *
 * <p>The candidates are the mill's five real active shifts, copied from {@code master_shift} rather
 * than invented, because the difficulty of this problem is a property of that specific set:</p>
 *
 * <pre>
 *   ds  Shift-1     06:00–14:00   480 work,  0 break
 *   g1  General-1   08:30–17:30   510 work, 30 break
 *   G2  General-2   08:45–17:45   510 work, 30 break   ← 15 minutes from General-1
 *   HS  Shift-2     14:00–22:00   480 work,  0 break
 *   FS  Shift-3     22:00–06:00⁺¹ 480 work,  0 break
 * </pre>
 *
 * <p>Their claim windows overlap heavily, so "which window contains the punch" decides nothing: an
 * 08:30 tap sits inside three of them. The two cases that matter most are the General-1/General-2
 * pair, which no rule reading the IN alone can separate, and the Shift-2/Shift-3 evening overlap.
 */
@DisplayName("Shift inference — matching punches to a shift without the roster")
class ShiftInferenceServiceTest {

    private final ShiftInferenceService service = new ShiftInferenceService();

    private static final LocalDate DAY = LocalDate.of(2026, 9, 14);

    private static MasterShift shift(int id, String code, String start, String end,
                                     boolean nextDay, int work, int brk) {
        return MasterShift.builder()
                .shiftId(id)
                .shiftCode(code)
                .shiftName(code)
                .startTime(LocalTime.parse(start))
                .endTime(LocalTime.parse(end))
                .isNextDay(nextDay)
                .workDurationMins(work)
                .breakDurationMins(brk)
                .isActive(true)
                .build();
    }

    private static final MasterShift DS = shift(1, "ds", "06:00", "14:00", false, 480, 0);
    private static final MasterShift G1 = shift(2, "g1", "08:30", "17:30", false, 510, 30);
    private static final MasterShift G2 = shift(3, "G2", "08:45", "17:45", false, 510, 30);
    private static final MasterShift HS = shift(4, "HS", "14:00", "22:00", false, 480, 0);
    private static final MasterShift FS = shift(5, "FS", "22:00", "06:00", true,  480, 0);

    private static final List<MasterShift> ALL = List.of(DS, G1, G2, HS, FS);

    private ShiftInferenceService.Inference infer(String in, String out) {
        Optional<ShiftInferenceService.Inference> r = service.infer(
                DAY,
                in  != null ? LocalTime.parse(in)  : null,
                out != null ? LocalTime.parse(out) : null,
                ALL);
        assertTrue(r.isPresent(), "a punch should always match some shift");
        return r.get();
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  1. Ordinary days
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("an early arrival and an overtime departure still match their own shift")
    void cleanDayShift() {
        var r = infer("05:52", "14:20");
        assertEquals("ds", r.shift().getShiftCode());
        assertEquals(8 + 20, r.score(), "8 min early in + 20 min late out");
        assertEquals(ShiftInferenceService.Basis.BOTH_EDGES, r.basis());
    }

    @Test
    @DisplayName("an exact match on both punches scores zero")
    void exactMatchScoresZero() {
        var r = infer("08:45", "17:45");
        assertEquals("G2", r.shift().getShiftCode());
        assertEquals(0, r.score());
    }

    @Test
    @DisplayName("the afternoon shift is picked on its own pattern")
    void afternoonShift() {
        assertEquals("HS", infer("14:05", "22:10").shift().getShiftCode());
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  2. The case that caused the previous attempt to be reverted
    //
    //  Matching on the nearest start time alone put an 08:35 arrival on General-1, measuring the
    //  day at 510 expected minutes instead of 480 and recording a 2 h 35 m late arrival as on
    //  time. The departure is what settles it, so the score has to read both edges.
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("a late arrival on Shift-1 is NOT mistaken for General-1")
    void lateArrivalStaysOnItsOwnShift() {
        var r = infer("08:35", "14:10");

        assertEquals("ds", r.shift().getShiftCode(),
                "the 14:10 departure belongs to Shift-1; only an IN-only rule picks General-1 here");
        assertEquals(155 + 10, r.score());

        // The rule it replaces, spelled out: on the IN alone General-1 would have won.
        assertEquals("g1", service.infer(DAY, LocalTime.parse("08:35"), null, ALL)
                .orElseThrow().shift().getShiftCode(),
                "IN-only genuinely cannot tell these apart — which is why the pair is scored");
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  3. General-1 versus General-2 — fifteen minutes apart, identical in every other respect
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("the General pair")
    class GeneralPair {

        @Test
        @DisplayName("General-1 wins when the punches sit closer to its edges")
        void leansGeneralOne() {
            var r = infer("08:30", "17:40");
            assertEquals("g1", r.shift().getShiftCode());
            assertEquals(0 + 10, r.score());       // G2 would have scored 15 + 5 = 20
        }

        @Test
        @DisplayName("General-2 wins when they sit closer to its edges")
        void leansGeneralTwo() {
            var r = infer("08:44", "17:44");
            assertEquals("G2", r.shift().getShiftCode());
            assertEquals(1 + 1, r.score());        // G1 would have scored 14 + 14 = 28
        }

        @Test
        @DisplayName("pay is unaffected by which of the two wins — both are 510 minutes")
        void theSwapIsPayNeutral() {
            assertEquals(G1.getWorkDurationMins(), G2.getWorkDurationMins());
            assertEquals(G1.getBreakDurationMins(), G2.getBreakDurationMins());
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  4. The evening overlap — Shift-3 has a 3-hour early-in where the others have 45 minutes
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("a 19:30 arrival with a 22:05 departure is an afternoon shift, not a night one")
    void departureSettlesTheEveningOverlap() {
        var r = infer("19:30", "22:05");
        assertEquals("HS", r.shift().getShiftCode());
        assertEquals(330 + 5, r.score());          // FS would have scored 150 + 475 = 625
    }

    @Test
    @DisplayName("the same 19:30 arrival alone reads as an early night-shift start")
    void theSameArrivalAloneIsAmbiguous() {
        // Documented, not desirable: with one timestamp the nearest start is all there is, and
        // 19:30 is 2 h 30 m from Shift-3's start against 5 h 30 m from Shift-2's. A day like this
        // is exactly the one that should reach a human.
        var r = infer("19:30", null);
        assertEquals("FS", r.shift().getShiftCode());
        assertEquals(150, r.score());
        assertEquals(ShiftInferenceService.Basis.IN_ONLY, r.basis());
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  5. Night shift — the OUT is stored as a LocalTime that looks earlier than the IN
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("a night shift is matched even though its OUT time precedes its IN time")
    void nightShiftCrossingMidnight() {
        var r = infer("21:48", "06:12");
        assertEquals("FS", r.shift().getShiftCode());
        assertEquals(12 + 12, r.score(), "12 min early in, 12 min late out — on the following day");
    }

    @Test
    @DisplayName("without the next-day correction a night shift would score as a 16-hour error")
    void nightShiftWouldBeUnmatchableWithoutTheDayRoll() {
        // Guards the one line that rolls the OUT forward. If it regressed, |06:12 − 06:00| would
        // be computed against the wrong date and this day would land on a day shift instead.
        var r = infer("21:48", "06:12");
        assertTrue(r.score() < 60, "a correctly rolled night shift scores small, not in the hundreds");
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  6. Half a pair, and nothing at all
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("an IN-only day still gets a shift, so a missed out-punch keeps its thresholds")
    void inOnlyStillMatches() {
        var r = infer("06:05", null);
        assertEquals("ds", r.shift().getShiftCode());
        assertEquals(5, r.score());
        assertEquals(ShiftInferenceService.Basis.IN_ONLY, r.basis());
    }

    @Test
    @DisplayName("an OUT-only day matches on its departure")
    void outOnlyStillMatches() {
        var r = infer(null, "22:05");
        assertEquals("HS", r.shift().getShiftCode());
        assertEquals(5, r.score());
        assertEquals(ShiftInferenceService.Basis.OUT_ONLY, r.basis());
    }

    @Test
    @DisplayName("a day with no punches infers nothing — and needs nothing")
    void noPunchesInfersNothing() {
        assertTrue(service.infer(DAY, null, null, ALL).isEmpty());
    }

    @Test
    @DisplayName("no candidates means no inference rather than a guess")
    void noShiftsInfersNothing() {
        assertTrue(service.infer(DAY, LocalTime.of(6, 0), LocalTime.of(14, 0), List.of()).isEmpty());
        assertTrue(service.infer(DAY, LocalTime.of(6, 0), LocalTime.of(14, 0), null).isEmpty());
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  7. Determinism — the roster takes no part, so ties resolve on the shift itself
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("a tie goes to the earlier start time, whatever order the candidates arrive in")
    void tieBreakIsDeterministic() {
        // Two shifts equidistant from a 10:00 arrival: 09:00 and 11:00, both one hour away.
        MasterShift early = shift(20, "EARLY", "09:00", "17:00", false, 480, 0);
        MasterShift later = shift(21, "LATER", "11:00", "19:00", false, 480, 0);

        var a = service.infer(DAY, LocalTime.of(10, 0), null, List.of(early, later)).orElseThrow();
        var b = service.infer(DAY, LocalTime.of(10, 0), null, List.of(later, early)).orElseThrow();

        assertEquals("EARLY", a.shift().getShiftCode());
        assertEquals("EARLY", b.shift().getShiftCode(),
                "the winner must not depend on the order the rows came back from the database");
        assertEquals(a.score(), b.score());
    }

    @Test
    @DisplayName("a shift with null times is skipped rather than crashing the day")
    void malformedShiftsAreIgnored() {
        MasterShift broken = MasterShift.builder()
                .shiftId(30).shiftCode("BROKEN").shiftName("BROKEN").isActive(true).build();

        var r = service.infer(DAY, LocalTime.parse("05:52"), LocalTime.parse("14:20"),
                List.of(broken, DS)).orElseThrow();
        assertEquals("ds", r.shift().getShiftCode());
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  8. The score is the signal for "no shift really explains this"
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("punches nothing explains still return a shift, but with a score that says so")
    void implausibleDayScoresHigh() {
        // 03:00 to 04:00: an hour in the middle of the night, inside no shift's working pattern.
        var r = infer("03:00", "04:00");
        assertTrue(r.score() > 500,
                "a large score is what marks a day as needing a human, rather than refusing to "
                        + "measure it at all: score was " + r.score());
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  9. The expected-minutes helper must agree with the engine's own, for every real shift
    //
    //  ShiftInferenceService.expectedWorkMins duplicates AttendanceService.resolveExpectedWorkMins,
    //  which is private to the engine. The comparison report divides by it, so a report that
    //  computed "expected" differently from the thing it reports on would be actively misleading.
    //  This test is what makes the duplication safe: change one and it fails.
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("expectedWorkMins agrees with the engine for all five shifts, and for the fallbacks")
    void expectedWorkMinsMatchesTheEngine() throws Exception {
        java.lang.reflect.Method engine = AttendanceService.class
                .getDeclaredMethod("resolveExpectedWorkMins", MasterShift.class);
        engine.setAccessible(true);

        MasterShift noWorkMins = shift(10, "NW", "09:00", "18:00", false, 0, 60);
        MasterShift nightNoWorkMins = shift(11, "NN", "22:00", "06:00", true, 0, 30);

        List<MasterShift> cases = new java.util.ArrayList<>(ALL);
        cases.add(noWorkMins);        // falls back to end − start − break
        cases.add(nightNoWorkMins);   // same, across midnight
        cases.add(null);              // no shift at all → the 480 default

        for (MasterShift s : cases) {
            int fromEngine = (int) engine.invoke(null, s);
            int fromHelper = ShiftInferenceService.expectedWorkMins(s);
            assertEquals(fromEngine, fromHelper,
                    "expected minutes disagree for " + (s == null ? "no shift" : s.getShiftCode()));
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  10. Cross-shift working — the mill moves people between shifts to hold a minimum crew
    //
    //  A worker allocated to Shift-1 who actually works Shift-3 is normal operational behaviour,
    //  not an exception. Measured against their ALLOCATED shift such a day reads as a fifteen-hour
    //  late arrival and lands in the correction grid. Measured against the shift they actually
    //  worked it is an ordinary present day.
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("a Shift-1 worker who works the night shift is matched to the night shift")
    void crossShiftWorkingMatchesTheShiftActuallyWorked() {
        var r = infer("21:50", "06:05");

        assertEquals("FS", r.shift().getShiftCode());
        assertEquals(10 + 5, r.score(), "10 min before 22:00, 5 min after 06:00 — a clean night shift");

        // And with the night shift measuring it, neither flag fires: 21:50 is inside FS's grace in
        // of 22:05, and 06:05 is past its grace out of 05:55. That is the whole point — the day
        // goes straight to the register instead of the correction grid.
    }

    @Test
    @DisplayName("a double shift matches nothing well, and the score says so")
    void aDoubleShiftIsNotExplainedByAnySingleShift() {
        // 05:55 to 22:10 is Shift-1 followed by Shift-2 — sixteen hours. No single shift describes
        // it, so the matcher returns the least-bad candidate rather than refusing, and the score is
        // far above the implausible threshold. The day still reaches a human, but through overtime
        // rather than through a mislabelled shift.
        var r = infer("05:55", "22:10");

        assertTrue(r.score() > 180,
                "a double shift must not look like a confident match; score was " + r.score());

        // Documented so the limitation is not a surprise: the winner here is a General shift,
        // because its edges happen to sit nearest the midpoint of a sixteen-hour span.
        assertEquals("g1", r.shift().getShiftCode());
        assertEquals(155 + 280, r.score());
    }
}
