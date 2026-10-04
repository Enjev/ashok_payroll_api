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
import com.jeevantech.payroll.service.attendance.OvertimeEligibilityPolicyFixtures.Emp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Attendance Correction for a Staff member from 1 September 2026: their working days carry no
 * overtime whatever was approved, no overtime flag is raised on them, and their weekly-off work is
 * decided as it always was.
 */
@DisplayName("Corrections — Staff and Trainees earn no overtime on a working day")
class AttendanceDecideOvertimeByCategoryTest {

    private static final String STAFF = "11511";
    private static final String WORKER = "10388";
    private static final LocalDate SEPT = LocalDate.of(2026, 9, 28);
    private static final LocalDate AUG = LocalDate.of(2026, 8, 28);

    private EmpAttendDecideStagingRepository stagingRepository;
    private EmpAttendDailySummaryRepository summaryRepository;
    private OvertimeService overtimeService;
    private AttendanceDecideService service;

    @BeforeEach
    void setUp() {
        stagingRepository = mock(EmpAttendDecideStagingRepository.class);
        summaryRepository = mock(EmpAttendDailySummaryRepository.class);
        overtimeService = mock(OvertimeService.class);
        service = new AttendanceDecideService(stagingRepository, summaryRepository, overtimeService,
                mock(EmpOvertimeRepository.class), mock(MonthlyAttendanceConsolidationService.class),
                OvertimeEligibilityPolicyFixtures.fromSeptember(Emp.staff(STAFF), Emp.worker(WORKER)));
        when(stagingRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(summaryRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(stagingRepository.findByDailySummarySummaryId(anyLong())).thenReturn(new ArrayList<>());
    }

    /** 11511 on 28 September: 14 hours at the mill, 840 minutes of overtime raised for approval. */
    private static EmpAttendDailySummary day(String empNo, LocalDate date, String status, int otMins) {
        return EmpAttendDailySummary.builder()
                .summaryId(900L)
                .employee(EmpMaster.builder().empNo(empNo).empName("Test").build())
                .branch(MasterBranch.builder().branchId(1).build())
                .attendDate(date)
                .shift(MasterShift.builder().shiftId(1).shiftName("General")
                        .startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(18, 0)).build())
                .status(status)
                .firstInTime(LocalTime.of(8, 0)).lastOutTime(LocalTime.of(22, 0))
                .totalWorkHours(new BigDecimal("13.00"))
                .overtimeMins(otMins)
                .build();
    }

    private void existing(EmpAttendDecideStaging... records) {
        when(stagingRepository.findByDailySummarySummaryId(900L)).thenReturn(new ArrayList<>(List.of(records)));
    }

    private static EmpAttendDecideStaging flag(EmpAttendDailySummary day, String type, String decision, Integer decidedOt) {
        return EmpAttendDecideStaging.builder().decideId(77L).dailySummary(day).employee(day.getEmployee())
                .branch(day.getBranch()).attendDate(day.getAttendDate()).flagType(type).decision(decision)
                .originalInTime(day.getFirstInTime()).originalOutTime(day.getLastOutTime())
                .originalOtMins(day.getOvertimeMins()).originalStatus(day.getStatus())
                .originalWorkHours(day.getTotalWorkHours()).decidedOtMins(decidedOt).build();
    }

    private List<String> flagsWritten() {
        ArgumentCaptor<EmpAttendDecideStaging> saved = ArgumentCaptor.forClass(EmpAttendDecideStaging.class);
        verify(stagingRepository, atLeast(0)).save(saved.capture());
        return saved.getAllValues().stream().map(EmpAttendDecideStaging::getFlagType).toList();
    }

    @Test
    @DisplayName("a Staff day raises no overtime flag, and its overtime request is withdrawn")
    void noOvertimeFlagForStaff() {
        EmpAttendDailySummary day = day(STAFF, SEPT, "PRESENT", 840);

        service.syncStagingForSummary(day);

        assertThat(day.getOvertimeMins()).isZero();
        assertThat(flagsWritten()).doesNotContain("OT_ABOVE_THRESHOLD");
        verify(overtimeService).cancelCorrectionOvertime(eq(STAFF), eq(SEPT), anyString());
    }

    @Test
    @DisplayName("overtime approved on a Staff working day is removed on recompute")
    void approvedStaffOvertimeIsRemoved() {
        EmpAttendDailySummary day = day(STAFF, SEPT, "PRESENT", 0);
        existing(flag(day, "OT_ABOVE_THRESHOLD", "APPROVED", 240));

        service.syncStagingForSummary(day);

        assertThat(day.getOvertimeMins()).as("the hold would have restored 240").isZero();
    }

    @Test
    @DisplayName("a Worker's approved overtime is untouched")
    void workerOvertimeIsKept() {
        EmpAttendDailySummary day = day(WORKER, SEPT, "PRESENT", 0);
        existing(flag(day, "OT_ABOVE_THRESHOLD", "APPROVED", 240));

        service.syncStagingForSummary(day);

        assertThat(day.getOvertimeMins()).isEqualTo(240);
        verify(overtimeService, never()).cancelCorrectionOvertime(anyString(), any(), anyString());
    }

    @Test
    @DisplayName("a Staff member's weekly-off work keeps the overtime its reviewer approved")
    void staffWeekOffIsUnchanged() {
        EmpAttendDailySummary day = day(STAFF, SEPT, "WEEK_OFF", 0);
        existing(flag(day, "WEEKOFF_PUNCH", "APPROVED", 480));

        service.syncStagingForSummary(day);

        assertThat(day.getOvertimeMins()).isEqualTo(480);
    }

    @Test
    @DisplayName("a Staff day in August keeps the overtime approved on it")
    void augustIsUntouched() {
        EmpAttendDailySummary day = day(STAFF, AUG, "PRESENT", 0);
        existing(flag(day, "OT_ABOVE_THRESHOLD", "APPROVED", 240));

        service.syncStagingForSummary(day);

        assertThat(day.getOvertimeMins()).isEqualTo(240);
    }

    @Test
    @DisplayName("approving a Staff day settles its times and raises no overtime request")
    void approvingStaffRaisesNoOvertime() {
        EmpAttendDailySummary day = day(STAFF, SEPT, "PRESENT", 0);
        EmpAttendDecideStaging record = flag(day, "LATE_IN", "PENDING", null);
        record.setOriginalOtMins(300);
        when(stagingRepository.findByIdWithFetches(77L)).thenReturn(Optional.of(record));
        when(summaryRepository.findById(900L)).thenReturn(Optional.of(day));

        AttendanceDecideResponse response = service.approve(77L, null);

        assertThat(record.getDecidedOtMins()).isZero();
        assertThat(response.getDecidedOtMins()).isZero();
        verify(overtimeService, never()).raiseFromAttendanceCorrection(any(), anyInt());
        assertThat(day.getOvertimeMins()).isZero();
    }

    @Test
    @DisplayName("editing a Staff working day drops the overtime; marking it a weekly-off keeps it")
    void editingStaffOvertime() {
        EmpAttendDailySummary day = day(STAFF, SEPT, "PRESENT", 0);
        EmpAttendDecideStaging record = flag(day, "WEEKOFF_PUNCH", "PENDING", null);
        when(stagingRepository.findByIdWithFetches(77L)).thenReturn(Optional.of(record));

        service.edit(77L, AttendanceDecideRequest.builder().decidedOtMins(120).decidedStatus("PRESENT").build());
        assertThat(record.getDecidedOtMins()).isZero();

        record.setDecision("PENDING");
        service.edit(77L, AttendanceDecideRequest.builder().decidedOtMins(120).decidedStatus("WEEK_OFF").build());
        assertThat(record.getDecidedOtMins()).isEqualTo(120);
    }

    @Test
    @DisplayName("the correction page is told the category earns no overtime")
    void theResponseSaysSo() {
        EmpAttendDailySummary staffDay = day(STAFF, SEPT, "PRESENT", 0);
        EmpAttendDailySummary workerDay = day(WORKER, SEPT, "PRESENT", 0);
        when(stagingRepository.findPendingByEmployeesAndDateRange(any(), any(), any())).thenReturn(List.of(
                flag(staffDay, "LATE_IN", "PENDING", null), flag(workerDay, "LATE_IN", "PENDING", null)));

        List<AttendanceDecideResponse> rows = service.getPendingForEmployees(List.of(STAFF, WORKER), SEPT, SEPT);

        assertThat(rows.get(0).getSalaryCategoryName()).isEqualTo("Staff");
        assertThat(rows.get(0).getCategoryEarnsOvertime()).isFalse();
        assertThat(rows.get(1).getCategoryEarnsOvertime()).isTrue();
    }
}
