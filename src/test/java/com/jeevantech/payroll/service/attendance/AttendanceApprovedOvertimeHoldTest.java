package com.jeevantech.payroll.service.attendance;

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
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * An approved day keeps the overtime outcome its reviewer approved when it is recomputed.
 *
 * <p>Reprocessing September put 1,487 hours of overtime back on 109 days whose corrections had been
 * approved with no overtime (74 hours before), because nothing but an overtime request could hold
 * the register — and approving without OT raises none.
 */
@DisplayName("Corrections — an approved day keeps its approved overtime")
class AttendanceApprovedOvertimeHoldTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 14);

    private EmpAttendDecideStagingRepository stagingRepository;
    private OvertimeService overtimeService;
    private AttendanceDecideService service;

    @BeforeEach
    void setUp() {
        stagingRepository = mock(EmpAttendDecideStagingRepository.class);
        overtimeService = mock(OvertimeService.class);
        EmpAttendDailySummaryRepository summaryRepository = mock(EmpAttendDailySummaryRepository.class);
        service = new AttendanceDecideService(stagingRepository, summaryRepository, overtimeService,
                mock(EmpOvertimeRepository.class), mock(MonthlyAttendanceConsolidationService.class),
                OvertimeEligibilityPolicyFixtures.off());
        when(stagingRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(summaryRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    /** 10347 on 14 September: 1,092 minutes the recompute found, which the reviewer had removed. */
    private static EmpAttendDailySummary recomputedDay() {
        return EmpAttendDailySummary.builder()
                .summaryId(501L)
                .employee(EmpMaster.builder().empNo("10347").build())
                .branch(MasterBranch.builder().branchId(1).build())
                .attendDate(DAY)
                .shift(MasterShift.builder().shiftId(1).shiftName("Shift-1").build())
                .status("PRESENT")
                .firstInTime(LocalTime.of(5, 59, 46)).lastOutTime(LocalTime.of(8, 12, 5))
                .totalWorkHours(new BigDecimal("26.20"))
                .overtimeMins(1092)
                .build();
    }

    private void existing(EmpAttendDecideStaging... records) {
        when(stagingRepository.findByDailySummarySummaryId(501L)).thenReturn(new ArrayList<>(List.of(records)));
    }

    private static EmpAttendDecideStaging flag(String type, String decision, int decidedOt) {
        return EmpAttendDecideStaging.builder().decideId(9L).flagType(type).decision(decision)
                .attendDate(DAY).originalOtMins(1092).decidedOtMins(decidedOt).build();
    }

    @Test
    @DisplayName("OT approved away stays away after a recompute (10347)")
    void overtimeApprovedAwayStaysAway() {
        existing(flag("OT_ABOVE_THRESHOLD", "APPROVED", 0));
        EmpAttendDailySummary day = recomputedDay();

        service.syncStagingForSummary(day);

        assertThat(day.getOvertimeMins()).as("was put back to 1,092 by the September reprocess").isZero();
    }

    @Test
    @DisplayName("a day approved for another reason does not get unreviewed OT either (11374)")
    void aSiblingApprovalHoldsToo() {
        existing(flag("MISSED_OUT", "APPROVED", 0));
        EmpAttendDailySummary day = recomputedDay();

        service.syncStagingForSummary(day);

        assertThat(day.getOvertimeMins()).isZero();
    }

    @Test
    @DisplayName("OT approved before the gate keeps its approved minutes (10388, 240 of 261)")
    void preGateApprovedOvertimeIsKept() {
        existing(flag("OT_ABOVE_THRESHOLD", "APPROVED", 240));
        EmpAttendDailySummary day = recomputedDay();

        service.syncStagingForSummary(day);

        assertThat(day.getOvertimeMins()).as("the first hold wiped 293 approved hours to 0").isEqualTo(240);
    }

    @Test
    @DisplayName("approved minutes come back on a day a recompute left at 0")
    void approvedOvertimeIsRestoredFromZero() {
        existing(flag("OT_ABOVE_THRESHOLD", "APPROVED", 240));
        EmpAttendDailySummary day = recomputedDay();
        day.setOvertimeMins(0);

        service.syncStagingForSummary(day);

        assertThat(day.getOvertimeMins()).isEqualTo(240);
    }

    @Test
    @DisplayName("with a late-in and an OT flag both approved, the day holds the OT the reviewer set (12799)")
    void theLargestApprovedValueHolds() {
        existing(flag("LATE_IN", "APPROVED", 210), flag("OT_ABOVE_THRESHOLD", "APPROVED", 250));
        EmpAttendDailySummary day = recomputedDay();

        service.syncStagingForSummary(day);

        assertThat(day.getOvertimeMins()).isEqualTo(250);
    }

    @Test
    @DisplayName("a day nobody has decided keeps the overtime its punches show")
    void anUndecidedDayKeepsItsOvertime() {
        existing(flag("OT_ABOVE_THRESHOLD", "PENDING", 1092));
        EmpAttendDailySummary day = recomputedDay();

        service.syncStagingForSummary(day);

        assertThat(day.getOvertimeMins()).isEqualTo(1092);
    }

    @Test
    @DisplayName("an approved overtime request still decides the register, as before")
    void anApprovedRequestStillDecides() {
        existing(flag("OT_ABOVE_THRESHOLD", "APPROVED", 300));
        when(overtimeService.getCorrectionOtStatus("10347", DAY)).thenReturn("APPROVED");
        when(overtimeService.getApprovedCorrectionOtMins("10347", DAY)).thenReturn(300);
        EmpAttendDailySummary day = recomputedDay();

        service.syncStagingForSummary(day);

        assertThat(day.getOvertimeMins()).isEqualTo(300);
    }
}
