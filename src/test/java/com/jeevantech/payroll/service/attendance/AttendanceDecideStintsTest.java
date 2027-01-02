package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.AttendanceDecideRequest;
import com.jeevantech.payroll.dto.response.tams.AttendanceDecideResponse;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendDecideStaging;
import com.jeevantech.payroll.exception.ValidationException;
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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** HR settles a split day stint by stint: 05:37 to 21:02, then 00:26 to 01:01 the next morning. */
@DisplayName("Corrections — a day settled stint by stint")
class AttendanceDecideStintsTest {

    private static final LocalDate DAY = LocalDate.of(2027, 1, 1);
    private static final AttendanceStint FIRST = stint(DAY.atTime(5, 37), DAY.atTime(21, 2), true);
    private static final AttendanceStint SECOND =
            stint(DAY.plusDays(1).atTime(0, 26), DAY.plusDays(1).atTime(1, 1), true);

    private EmpAttendDecideStagingRepository stagingRepository;
    private OvertimeService overtimeService;
    private AttendanceDecideService service;
    private EmpAttendDailySummary day;
    private EmpAttendDecideStaging record;

    private static AttendanceStint stint(LocalDateTime in, LocalDateTime out, boolean counted) {
        return new AttendanceStint(in, out, counted);
    }

    @BeforeEach
    void setUp() {
        stagingRepository = mock(EmpAttendDecideStagingRepository.class);
        overtimeService = mock(OvertimeService.class);
        EmpAttendDailySummaryRepository days = mock(EmpAttendDailySummaryRepository.class);
        service = new AttendanceDecideService(stagingRepository, days, overtimeService,
                mock(EmpOvertimeRepository.class), mock(MonthlyAttendanceConsolidationService.class),
                OvertimeEligibilityPolicyFixtures.off());
        service.stintCorrectionPolicy = new StintCorrectionPolicy("2027-01-01");

        useDay(DAY);
        when(stagingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(days.findById(7L)).thenAnswer(inv -> Optional.of(day));
    }

    private void useDay(LocalDate date) {
        day = EmpAttendDailySummary.builder()
                .summaryId(7L).employee(EmpMaster.builder().empNo("12935").build())
                .branch(MasterBranch.builder().branchId(1).build()).attendDate(date)
                .shift(MasterShift.builder().shiftId(1).shiftName("General-1")
                        .workDurationMins(510).breakDurationMins(30).build())
                .status("PRESENT").firstInTime(LocalTime.of(5, 37)).lastOutTime(LocalTime.of(1, 1))
                .totalWorkHours(new BigDecimal("15.48")).overtimeMins(419)
                .sessionCount(2).unworkedGapMins(204).build();
        record = EmpAttendDecideStaging.builder()
                .decideId(55L).flagType("SPLIT_SESSIONS").decision("PENDING")
                .employee(day.getEmployee()).branch(day.getBranch()).dailySummary(day).attendDate(date)
                .originalInTime(LocalTime.of(5, 37)).originalOutTime(LocalTime.of(1, 1))
                .originalWorkHours(new BigDecimal("15.48")).originalOtMins(419).originalStatus("PRESENT")
                .build();
        when(stagingRepository.findByIdWithFetches(55L)).thenReturn(Optional.of(record));
        when(stagingRepository.findByDailySummarySummaryId(7L)).thenReturn(new ArrayList<>(List.of(record)));
    }

    private AttendanceDecideResponse edit(AttendanceStint... stints) {
        return service.edit(55L, AttendanceDecideRequest.builder()
                .decidedStints(List.of(stints)).decidedStatus("PRESENT").build());
    }

    @Test
    @DisplayName("both stints are kept, and the hours are theirs less one break")
    void bothStintsAreKept() {
        AttendanceDecideResponse r = edit(FIRST, SECOND);

        assertThat(r.getDecidedStints()).containsExactly(FIRST, SECOND);
        assertThat(r.getDecidedInTime()).isEqualTo(LocalTime.of(5, 37));
        assertThat(r.getDecidedOutTime()).isEqualTo(LocalTime.of(1, 1));
        assertThat(r.getDecidedWorkHours()).isEqualByComparingTo("15.50"); // 925 + 35 - 30 = 930
    }

    @Test
    @DisplayName("only the first stint counted: the second stays on record, unticked")
    void onlyTheFirst() {
        AttendanceStint off = stint(SECOND.inTime(), SECOND.outTime(), false);
        AttendanceDecideResponse r = edit(FIRST, off);

        assertThat(r.getDecidedStints()).containsExactly(FIRST, off);
        assertThat(r.getDecidedOutTime()).isEqualTo(LocalTime.of(21, 2));
        assertThat(r.getDecidedWorkHours()).isEqualByComparingTo("14.92");
    }

    @Test
    @DisplayName("only the second stint counted")
    void onlyTheSecond() {
        AttendanceDecideResponse r = edit(stint(FIRST.inTime(), null, false), SECOND);

        assertThat(r.getDecidedInTime()).isEqualTo(LocalTime.of(0, 26));
        assertThat(r.getDecidedOutTime()).isEqualTo(LocalTime.of(1, 1));
        assertThat(r.getDecidedWorkHours()).isEqualByComparingTo("0.08");
    }

    @Test
    @DisplayName("overtime left empty is no overtime, never the punches' figure")
    void overtimeIsOnlyWhatHrEnters() {
        assertThat(edit(FIRST, SECOND).getDecidedOtMins()).isZero();

        service.approve(55L, null);

        verify(overtimeService, never()).raiseFromAttendanceCorrection(any(), anyInt());
        assertThat(day.getOvertimeMins()).isZero();
    }

    @Test
    @DisplayName("overtime HR enters is raised once for the day")
    void enteredOvertimeIsRaised() {
        service.edit(55L, AttendanceDecideRequest.builder()
                .decidedStints(List.of(FIRST, SECOND)).decidedOtMins(120).build());
        service.approve(55L, null);

        verify(overtimeService).raiseFromAttendanceCorrection(record, 120);
    }

    @Test
    @DisplayName("approval puts both stints on the day, a recompute keeps them and a revert clears them")
    void approveRecomputeRevert() {
        edit(FIRST, SECOND);
        service.approve(55L, null);
        assertThat(AttendanceStints.fromJson(day.getApprovedStints())).containsExactly(FIRST, SECOND);

        day.setApprovedStints(null);
        day.setTotalWorkHours(new BigDecimal("15.48"));
        service.syncStagingForSummary(day);
        assertThat(AttendanceStints.fromJson(day.getApprovedStints())).containsExactly(FIRST, SECOND);
        assertThat(day.getTotalWorkHours()).isEqualByComparingTo("15.50");

        service.revert(55L);
        assertThat(day.getApprovedStints()).isNull();
        assertThat(record.getDecidedStints()).isNull();
        assertThat(day.getLastOutTime()).isEqualTo(LocalTime.of(1, 1));
        assertThat(day.getTotalWorkHours()).isEqualByComparingTo("15.48");
    }

    @Test
    @DisplayName("a split day cannot be approved before HR has confirmed it")
    void splitDayNeedsReview() {
        assertThatThrownBy(() -> service.approve(55L, null))
                .isInstanceOf(ValidationException.class).hasMessageContaining("more than one stint");
        assertThat(record.getDecision()).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("an ordinary day is still approved as it is")
    void ordinaryDayIsUnchanged() {
        day.setSessionCount(1);
        service.approve(55L, null);

        assertThat(record.getDecision()).isEqualTo("APPROVED");
        verify(overtimeService).raiseFromAttendanceCorrection(record, 419);
    }

    @Test
    @DisplayName("a missing stint can be added to an ordinary day")
    void aStintCanBeAdded() {
        day.setSessionCount(1);
        assertThat(edit(SECOND, FIRST).getDecidedStints()).containsExactly(FIRST, SECOND);
    }

    @Test
    @DisplayName("a bulk status change keeps the stints and overtime already entered")
    void bulkEditKeepsStints() {
        service.edit(55L, AttendanceDecideRequest.builder()
                .decidedStints(List.of(FIRST, SECOND)).decidedOtMins(120).build());

        AttendanceDecideResponse r = service.edit(55L,
                AttendanceDecideRequest.builder().decidedStatus("HALF_DAY").build());

        assertThat(r.getDecidedStints()).containsExactly(FIRST, SECOND);
        assertThat(r.getDecidedOtMins()).isEqualTo(120);
    }

    @Test
    @DisplayName("incomplete, reversed and overlapping stints are refused")
    void badStintsAreRefused() {
        assertThatThrownBy(() -> edit(stint(FIRST.inTime(), null, true), SECOND))
                .hasMessageContaining("needs a punch in and a punch out");
        assertThatThrownBy(() -> edit(stint(FIRST.outTime(), FIRST.inTime(), true)))
                .hasMessageContaining("must be after");
        assertThatThrownBy(() -> edit(FIRST, stint(DAY.atTime(20, 0), DAY.atTime(23, 0), true)))
                .hasMessageContaining("overlap");
        assertThatThrownBy(() -> edit(stint(DAY.plusDays(5).atTime(8, 0), DAY.plusDays(5).atTime(9, 0), true)))
                .hasMessageContaining("within a day");
        assertThatThrownBy(() -> edit(stint(FIRST.inTime(), FIRST.outTime(), false)))
                .hasMessageContaining("Tick at least one stint");
    }

    @Test
    @DisplayName("December keeps working the old way and refuses stints")
    void decemberIsUntouched() {
        useDay(LocalDate.of(2026, 12, 31));

        assertThatThrownBy(() -> edit(FIRST, SECOND)).hasMessageContaining("before stint-wise correction");
        service.approve(55L, null);
        verify(overtimeService).raiseFromAttendanceCorrection(record, 419);
        assertThat(day.getApprovedStints()).isNull();
    }

    @Test
    @DisplayName("the register shows the punches' stints only while the day still has their in and out")
    void registerShowsWhatHrApproved() {
        WorkSessions.Day punches = new WorkSessions.Day(List.of(
                new WorkSessions.Session(FIRST.inTime(), FIRST.outTime()),
                new WorkSessions.Session(SECOND.inTime(), SECOND.outTime())));

        assertThat(AttendanceStints.fromPunches(punches, LocalTime.of(5, 37), LocalTime.of(1, 1)))
                .containsExactly(FIRST, SECOND);
        assertThat(AttendanceStints.fromPunches(punches, LocalTime.of(5, 37), LocalTime.of(17, 30)))
                .as("HR corrected the day to one in and out").isNull();
    }

    @Test
    @DisplayName("Save Edit is refused on a locked month")
    void lockedMonthRefusesTheEdit() {
        AttendanceLockService lock = mock(AttendanceLockService.class);
        doThrow(new ValidationException("locked")).when(lock).assertEditable(anyString(), any(LocalDate.class));
        service.attendanceLockService = lock;

        assertThatThrownBy(() -> edit(FIRST, SECOND)).hasMessageContaining("locked");
        assertThat(record.getDecision()).isEqualTo("PENDING");
    }
}
