package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.AttendanceDecideRequest;
import com.jeevantech.payroll.dto.response.tams.AttendanceDecideResponse;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendDecideStaging;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDecideStagingRepository;
import com.jeevantech.payroll.repository.tams.EmpOvertimeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * A split day goes to a person, and what they decide keeps the time between the stints out of the
 * day's hours.
 */
@DisplayName("Corrections — a split day")
class AttendanceDecideSplitSessionsTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 26);

    private EmpAttendDecideStagingRepository stagingRepository;
    private AttendanceDecideService service;
    private List<EmpAttendDecideStaging> saved;

    @BeforeEach
    void setUp() {
        stagingRepository = mock(EmpAttendDecideStagingRepository.class);
        EmpAttendDailySummaryRepository dailySummaryRepository = mock(EmpAttendDailySummaryRepository.class);
        service = new AttendanceDecideService(stagingRepository, dailySummaryRepository,
                mock(OvertimeService.class), mock(EmpOvertimeRepository.class),
                mock(MonthlyAttendanceConsolidationService.class),
                OvertimeEligibilityPolicyFixtures.off());

        saved = new ArrayList<>();
        when(stagingRepository.save(any())).thenAnswer(inv -> {
            saved.add(inv.getArgument(0));
            return inv.getArgument(0);
        });
        when(stagingRepository.findByDailySummarySummaryId(any())).thenReturn(new ArrayList<>());
    }

    private static EmpAttendDailySummary day(Integer gapMins, int otMins) {
        return EmpAttendDailySummary.builder()
                .summaryId(7L)
                .employee(EmpMaster.builder().empNo("10535").build())
                .branch(MasterBranch.builder().branchId(1).build())
                .attendDate(DAY)
                .shift(MasterShift.builder().shiftId(1).shiftName("General-1").build())
                .status("PRESENT")
                .firstInTime(LocalTime.of(8, 26)).lastOutTime(LocalTime.of(2, 50))
                .totalWorkHours(new BigDecimal("12.50"))
                .overtimeMins(otMins)
                .unworkedGapMins(gapMins)
                .build();
    }

    private List<String> flagsWritten() {
        return saved.stream().map(EmpAttendDecideStaging::getFlagType).distinct().toList();
    }

    @Test
    @DisplayName("a day with time outside its work sessions is flagged SPLIT_SESSIONS")
    void aSplitDayIsFlagged() {
        service.syncStagingForSummary(day(294, 270));

        assertThat(flagsWritten()).contains("SPLIT_SESSIONS", "OT_ABOVE_THRESHOLD");
    }

    @Test
    @DisplayName("a one-session day is not")
    void aOneSessionDayIsNotFlagged() {
        service.syncStagingForSummary(day(0, 0));

        assertThat(flagsWritten()).doesNotContain("SPLIT_SESSIONS");
    }

    @Test
    @DisplayName("nor is a day measured before the cutover")
    void aDayBeforeTheCutoverIsNotFlagged() {
        service.syncStagingForSummary(day(null, 0));

        assertThat(flagsWritten()).doesNotContain("SPLIT_SESSIONS");
    }

    @Test
    @DisplayName("a gap under an hour is not worth a correction")
    void aSmallGapIsNotFlagged() {
        service.syncStagingForSummary(day(45, 0));

        assertThat(flagsWritten()).doesNotContain("SPLIT_SESSIONS");
    }

    // ── Deciding a split day ─────────────────────────────────────────────────────────────────

    private EmpAttendDecideStaging pendingSplitFlag(EmpAttendDailySummary summary) {
        EmpAttendDecideStaging record = EmpAttendDecideStaging.builder()
                .decideId(55L).flagType("SPLIT_SESSIONS").decision("PENDING")
                .employee(summary.getEmployee()).branch(summary.getBranch()).dailySummary(summary)
                .attendDate(DAY)
                .originalInTime(LocalTime.of(8, 26)).originalOutTime(LocalTime.of(2, 50))
                .originalWorkHours(new BigDecimal("12.50")).originalOtMins(270).originalStatus("PRESENT")
                .build();
        when(stagingRepository.findByIdWithFetches(55L)).thenReturn(Optional.of(record));
        return record;
    }

    @Test
    @DisplayName("editing only the OT keeps the hours the sessions measured, not first-in to last-out")
    void editingWithoutNewTimesKeepsTheSessionHours() {
        pendingSplitFlag(day(294, 270));

        AttendanceDecideResponse r = service.edit(55L, AttendanceDecideRequest.builder()
                .decidedOtMins(240).build());

        assertThat(r.getDecidedWorkHours())
                .as("08:26 to 02:50 would be 18.40 — the gap counted as work")
                .isEqualByComparingTo(new BigDecimal("12.50"));
        assertThat(r.getDecidedOtMins()).isEqualTo(240);
    }

    @Test
    @DisplayName("worked minutes settled from the sessions become the day's hours")
    void settledWorkedMinutesAreTheHours() {
        pendingSplitFlag(day(962, 0));

        AttendanceDecideResponse r = service.edit(55L, AttendanceDecideRequest.builder()
                .decidedWorkMins(929).decidedOtMins(449).build());

        assertThat(r.getDecidedWorkHours()).isEqualByComparingTo(new BigDecimal("15.48"));
    }

    @Test
    @DisplayName("impossible worked minutes are refused")
    void impossibleWorkedMinutesAreRefused() {
        pendingSplitFlag(day(294, 270));

        assertThatThrownBy(() -> service.edit(55L, AttendanceDecideRequest.builder()
                .decidedWorkMins(24 * 60).build()))
                .hasMessageContaining("Worked minutes");
    }

    @Test
    @DisplayName("changing the times on a split day still recomputes from them, as before")
    void newTimesAreStillRecomputed() {
        pendingSplitFlag(day(294, 270));

        AttendanceDecideResponse r = service.edit(55L, AttendanceDecideRequest.builder()
                .decidedInTime(LocalTime.of(9, 0)).decidedOutTime(LocalTime.of(18, 0)).build());

        assertThat(r.getDecidedWorkHours()).isEqualByComparingTo(new BigDecimal("9.00"));
    }

    @Test
    @DisplayName("an ordinary day's edit is unchanged: hours from the times")
    void anOrdinaryDayEditIsUnchanged() {
        pendingSplitFlag(day(0, 270));

        AttendanceDecideResponse r = service.edit(55L, AttendanceDecideRequest.builder()
                .decidedOtMins(200).build());

        assertThat(r.getDecidedWorkHours()).isEqualByComparingTo(new BigDecimal("18.40"));
    }

    // ── What the correction screen is shown ──────────────────────────────────────────────────

    @Test
    @DisplayName("the screen gets each stint, the worked minutes, the span and the shift figures")
    void theScreenIsShownTheSessions() {
        WorkSessions.Day sessions = WorkSessions.of(List.of(
                new WorkSessions.Tap(DAY.atTime(8, 26), WorkSessions.Kind.IN),
                new WorkSessions.Tap(DAY.atTime(17, 37), WorkSessions.Kind.OUT),
                new WorkSessions.Tap(DAY.atTime(22, 31), WorkSessions.Kind.IN),
                new WorkSessions.Tap(DAY.plusDays(1).atTime(2, 50), WorkSessions.Kind.OUT)));
        EmpAttendDailySummary summary = day(294, 270);
        summary.setShift(MasterShift.builder().workDurationMins(480).breakDurationMins(60).build());

        AttendanceDecideResponse r = AttendanceDecideResponse.builder().summaryId(7L).build();
        CorrectionSessionService.describe(r, sessions, summary);

        assertThat(r.getSessions()).hasSize(2);
        assertThat(r.getSessions().get(0).getInTime()).isEqualTo(DAY.atTime(8, 26));
        assertThat(r.getSessions().get(1).getOutTime()).isEqualTo(DAY.plusDays(1).atTime(2, 50));
        assertThat(r.getSessions().get(1).getMinutes()).isEqualTo(259);
        assertThat(r.getWorkedMins()).isEqualTo(810);
        assertThat(r.getSpanMins()).isEqualTo(1104);
        assertThat(r.getUnworkedGapMins()).isEqualTo(294);
        assertThat(r.getExpectedWorkMins()).isEqualTo(480);
        assertThat(r.getBreakMins()).isEqualTo(60);
    }

    @Test
    @DisplayName("a stint with no punch-out is shown open, with no minutes")
    void anOpenStintIsShownOpen() {
        WorkSessions.Day sessions = WorkSessions.of(List.of(
                new WorkSessions.Tap(DAY.atTime(5, 44), WorkSessions.Kind.IN),
                new WorkSessions.Tap(DAY.atTime(21, 46), WorkSessions.Kind.IN),
                new WorkSessions.Tap(DAY.plusDays(1).atTime(6, 5), WorkSessions.Kind.OUT)));

        AttendanceDecideResponse r = AttendanceDecideResponse.builder().summaryId(7L).build();
        CorrectionSessionService.describe(r, sessions, null);

        assertThat(r.getSessions().get(0).getOutTime()).isNull();
        assertThat(r.getSessions().get(0).getMinutes()).isZero();
        assertThat(r.getWorkedMins()).isEqualTo(499);
    }
}
