package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendDecideStaging;
import com.jeevantech.payroll.repository.tams.EmpAttendDecideStagingRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpOvertimeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

/**
 * <h1>A correction must disappear when the day stops being wrong</h1>
 *
 * <p>{@code syncStagingForSummary} deletes the flags a day no longer earns, then writes the ones it
 * does. Both halves run inside one {@code REQUIRES_NEW} transaction, so anything that throws in the
 * second half undoes the first half's deletions — and the caller logged the throw as
 * "non-critical" and carried on.
 *
 * <p>The thing that threw was ordinary: {@code EmpAttendDailySummary.shift} is
 * {@code FetchType.LAZY}, and {@code REQUIRES_NEW} suspends the persistence context that owns the
 * proxy. Writing a new flag reads {@code shift.getShiftName()} for display, which initialises it.
 *
 * <p>Production consequence, measured 1–22 September: <b>395 of 903</b> pending "missing punch-out"
 * corrections — 44% of that queue — sat on days that were complete and PRESENT. Every one was on a
 * day that also needed a new flag written, which is the only path that touches the shift. The
 * business reported it as "MISSED OUT was 63 records, but the OUT punch is in the raw punch table",
 * and for most of those rows the day was simply fine.
 *
 * <p>These tests pin the invariant that matters: <b>a stale flag is removed even when writing the
 * replacement fails.</b> Losing a display name is survivable; leaving a false correction on an
 * operator's screen is not — a queue full of rows nobody can action is a queue nobody reads.
 */
@DisplayName("Correction sync — a stale flag must never survive")
class AttendanceDecideStaleFlagTest {

    private EmpAttendDecideStagingRepository stagingRepository;
    private EmpAttendDailySummaryRepository dailySummaryRepository;
    private AttendanceDecideService service;

    private List<EmpAttendDecideStaging> deleted;

    @BeforeEach
    void setUp() {
        stagingRepository = mock(EmpAttendDecideStagingRepository.class);
        dailySummaryRepository = mock(EmpAttendDailySummaryRepository.class);
        OvertimeService overtimeService = mock(OvertimeService.class);
        EmpOvertimeRepository overtimeRepository = mock(EmpOvertimeRepository.class);
        MonthlyAttendanceConsolidationService consolidation =
                mock(MonthlyAttendanceConsolidationService.class);

        service = new AttendanceDecideService(stagingRepository, dailySummaryRepository,
                overtimeService, overtimeRepository, consolidation, OvertimeEligibilityPolicyFixtures.off());

        deleted = new ArrayList<>();
        doAnswer(inv -> { deleted.add(inv.getArgument(0)); return null; })
                .when(stagingRepository).delete(any(EmpAttendDecideStaging.class));
        when(stagingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    /** A day that is complete and present: late in, so it earns LATE_IN and nothing else. */
    private EmpAttendDailySummary completePresentDay(MasterShift shift) {
        return EmpAttendDailySummary.builder()
                .summaryId(9001L)
                .employee(EmpMaster.builder().empNo("10407").build())
                .attendDate(LocalDate.of(2026, 9, 22))
                .shift(shift)
                .status("PRESENT")
                .firstInTime(LocalTime.of(6, 30))
                .lastOutTime(LocalTime.of(15, 41))
                .isLateEntry(true)
                .overtimeMins(0)
                .build();
    }

    private EmpAttendDecideStaging staleMissedOut() {
        return EmpAttendDecideStaging.builder()
                .decideId(555L)
                .flagType("MISSED_OUT")
                .decision("PENDING")
                .attendDate(LocalDate.of(2026, 9, 22))
                .build();
    }

    private static MasterShift shift() {
        return MasterShift.builder()
                .shiftId(1).shiftCode("ds").shiftName("Shift-1")
                .startTime(LocalTime.of(6, 0)).endTime(LocalTime.of(14, 0)).isNextDay(false)
                .graceInTime(LocalTime.of(6, 5)).graceOutTime(LocalTime.of(13, 55))
                .workDurationMins(480).breakDurationMins(0).isActive(true)
                .build();
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("the day now has its punch-out, so the missing-punch-out flag is deleted")
    void aFlagTheDayNoLongerEarnsIsDeleted() {
        EmpAttendDailySummary summary = completePresentDay(shift());
        when(stagingRepository.findByDailySummarySummaryId(9001L))
                .thenReturn(new ArrayList<>(List.of(staleMissedOut())));

        service.syncStagingForSummary(summary);

        assertEquals(1, deleted.size(), "the stale flag must be removed");
        assertEquals("MISSED_OUT", deleted.get(0).getFlagType());
    }

    @Test
    @DisplayName("and it is STILL deleted when the shift cannot be read at all")
    void theFlagIsDeletedEvenWhenTheShiftProxyThrows() {
        // Reproduces the production failure: the lazy shift cannot initialise inside this
        // transaction. Before the fix this threw out of the whole method, the transaction rolled
        // back, and the deletion above was silently undone.
        MasterShift unreadable = mock(MasterShift.class);
        when(unreadable.getShiftName())
                .thenThrow(new org.hibernate.LazyInitializationException("could not initialize proxy"));
        when(unreadable.getShiftId()).thenReturn(1);
        when(unreadable.getStartTime()).thenReturn(LocalTime.of(6, 0));
        when(unreadable.getEndTime()).thenReturn(LocalTime.of(14, 0));
        when(unreadable.getGraceInTime()).thenReturn(LocalTime.of(6, 5));
        when(unreadable.getGraceOutTime()).thenReturn(LocalTime.of(13, 55));
        when(unreadable.getWorkDurationMins()).thenReturn(480);
        when(unreadable.getBreakDurationMins()).thenReturn(0);

        EmpAttendDailySummary summary = completePresentDay(unreadable);
        when(stagingRepository.findByDailySummarySummaryId(9001L))
                .thenReturn(new ArrayList<>(List.of(staleMissedOut())));

        assertDoesNotThrow(() -> service.syncStagingForSummary(summary),
                "an unreadable shift name must not abort the sync");

        assertEquals(1, deleted.size(),
                "the stale flag must be removed even though the replacement could not read the "
                        + "shift name — a false correction costs more than a missing label");
        assertEquals("MISSED_OUT", deleted.get(0).getFlagType());
    }

    @Test
    @DisplayName("a flag the day still earns is left alone")
    void aFlagTheDayStillEarnsSurvives() {
        EmpAttendDailySummary summary = completePresentDay(shift());
        EmpAttendDecideStaging stillValid = EmpAttendDecideStaging.builder()
                .decideId(556L).flagType("LATE_IN").decision("PENDING")
                .attendDate(LocalDate.of(2026, 9, 22)).build();
        when(stagingRepository.findByDailySummarySummaryId(9001L))
                .thenReturn(new ArrayList<>(List.of(stillValid)));

        service.syncStagingForSummary(summary);

        assertTrue(deleted.isEmpty(), "the day is genuinely late, so LATE_IN must stay");
    }

    @Test
    @DisplayName("a decision somebody already made is never deleted")
    void anAlreadyDecidedFlagIsNotTouched() {
        EmpAttendDailySummary summary = completePresentDay(shift());
        EmpAttendDecideStaging approved = EmpAttendDecideStaging.builder()
                .decideId(557L).flagType("MISSED_OUT").decision("APPROVED")
                .attendDate(LocalDate.of(2026, 9, 22)).build();
        when(stagingRepository.findByDailySummarySummaryId(9001L))
                .thenReturn(new ArrayList<>(List.of(approved)));

        service.syncStagingForSummary(summary);

        assertTrue(deleted.isEmpty(),
                "an approved decision is a record of what a human decided and must survive");
    }

    @Test
    @DisplayName("a half day with nothing else against it goes to correction")
    void aQuietHalfDayIsRaisedForVerification() {
        EmpAttendDailySummary summary = completePresentDay(shift());
        summary.setStatus("HALF_DAY");
        summary.setIsLateEntry(false);
        when(stagingRepository.findByDailySummarySummaryId(9001L)).thenReturn(new ArrayList<>());

        service.syncStagingForSummary(summary);

        assertTrue(summary.getRequiresAction());
        assertEquals("INSUFFICIENT_HOURS", summary.getActionType());
        verify(stagingRepository).save(argThat(r -> "INSUFFICIENT_HOURS".equals(r.getFlagType())));
    }

    @Test
    @DisplayName("a half day already flagged late gets no second row")
    void aFlaggedHalfDayIsNotRaisedTwice() {
        EmpAttendDailySummary summary = completePresentDay(shift());
        summary.setStatus("HALF_DAY");
        when(stagingRepository.findByDailySummarySummaryId(9001L)).thenReturn(new ArrayList<>());

        service.syncStagingForSummary(summary);

        assertEquals("LATE_IN", summary.getActionType());
        verify(stagingRepository, times(1)).save(any());
    }

    @Test
    @DisplayName("a present day short after a mid-day exit goes to correction")
    void aShortMiddayExitIsRaised() {
        EmpAttendDailySummary summary = completePresentDay(shift());
        summary.setIsLateEntry(false);
        summary.setMiddayShortMins(30);
        when(stagingRepository.findByDailySummarySummaryId(9001L)).thenReturn(new ArrayList<>());

        service.syncStagingForSummary(summary);

        assertEquals("SHORT_MIDDAY_EXIT", summary.getActionType());
    }
}
