package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.response.tams.AttendanceDecideResponse;
import com.jeevantech.payroll.dto.response.tams.OvertimeApprovalRowResponse;
import com.jeevantech.payroll.dto.response.tams.OvertimeResponse;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Overtime approvals queue — one row per employee-day, built on the server")
class OvertimeApprovalQueueServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 1);

    private OvertimeService overtimeService;
    private AttendanceDecideService decideService;
    private OvertimeApprovalQueueService service;

    private final OvertimeApprovalQueueService.Filter window = new OvertimeApprovalQueueService.Filter(
            DAY.minusDays(3), DAY.plusDays(3), null, null, null, null, null, null, null, null);
    private final OvertimeApprovalQueueService.Viewer approver =
            new OvertimeApprovalQueueService.Viewer("ADMIN001", false, true);

    @BeforeEach
    void setUp() {
        overtimeService = mock(OvertimeService.class);
        decideService = mock(AttendanceDecideService.class);
        service = new OvertimeApprovalQueueService(overtimeService, decideService, mock(EmpMasterRepository.class));

        when(overtimeService.getPendingApprovals("ADMIN001")).thenReturn(List.of());
        when(overtimeService.getAllApprovals("ADMIN001")).thenReturn(List.of());
        when(decideService.getPendingRecords(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of());
        when(decideService.getHistoryRecords(any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean()))
                .thenReturn(List.of());
    }

    private static AttendanceDecideResponse correction(long id, String empNo, String flag, int originalOt) {
        return AttendanceDecideResponse.builder()
                .decideId(id).empNo(empNo).empName("Emp " + empNo).attendDate(DAY).shiftName("Shift-1")
                .originalInTime(LocalTime.of(4, 54)).originalOutTime(LocalTime.of(14, 10))
                .originalOtMins(originalOt).flagType(flag).decision("PENDING").build();
    }

    private static OvertimeResponse request(long id, String empNo, String status) {
        return OvertimeResponse.builder()
                .overtimeId(id).empNo(empNo).empName("Emp " + empNo).shift("Shift-1").overtimeDate(DAY)
                .otStartTime(LocalTime.of(18, 0)).otEndTime(LocalTime.of(19, 0)).otMinutes(60)
                .status(status).source("EMPLOYEE_REQUEST").build();
    }

    @Test
    @DisplayName("two flags on one day carrying the same overtime show once, on the overtime flag")
    void sameDayFlagsCollapse() {
        when(decideService.getPendingRecords(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(correction(1, "12654", "LATE_IN", 75),
                        correction(2, "12654", "OT_ABOVE_THRESHOLD", 75)));

        List<OvertimeApprovalRowResponse> rows = service.pending(window, approver);

        assertEquals(1, rows.size());
        assertEquals("OT_ABOVE_THRESHOLD", rows.get(0).getFlagType());
        assertEquals(75, rows.get(0).getOtMinutes());
    }

    @Test
    @DisplayName("an overtime request replaces the correction that raised it")
    void requestWinsOverItsCorrection() {
        when(overtimeService.getPendingApprovals("ADMIN001")).thenReturn(List.of(request(9, "12654", "PENDING")));
        when(decideService.getPendingRecords(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(correction(2, "12654", "OT_ABOVE_THRESHOLD", 75)));

        List<OvertimeApprovalRowResponse> rows = service.pending(window, approver);

        assertEquals(1, rows.size());
        assertEquals(9L, rows.get(0).getOtRequestId());
    }

    @Test
    @DisplayName("a correction on a different day is not swallowed by a request")
    void otherDayStays() {
        when(overtimeService.getPendingApprovals("ADMIN001")).thenReturn(List.of(request(9, "12654", "PENDING")));
        AttendanceDecideResponse nextDay = correction(2, "12654", "OT_ABOVE_THRESHOLD", 75);
        nextDay.setAttendDate(DAY.plusDays(1));
        when(decideService.getPendingRecords(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(nextDay));

        assertEquals(2, service.pending(window, approver).size());
    }

    @Test
    @DisplayName("a correction with no overtime flag and under an hour is not an approval")
    void irrelevantCorrectionIgnored() {
        when(decideService.getPendingRecords(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(correction(1, "10001", "LATE_IN", 20)));

        assertTrue(service.pending(window, approver).isEmpty());
    }

    @Test
    @DisplayName("a viewer without Attendance Correction access sees requests only")
    void noCorrectionsWithoutAccess() {
        when(overtimeService.getPendingApprovals("ADMIN001")).thenReturn(List.of(request(9, "12654", "PENDING")));

        var requestsOnly = new OvertimeApprovalQueueService.Viewer("ADMIN001", false, false);
        List<OvertimeApprovalRowResponse> rows = service.pending(window, requestsOnly);

        assertEquals(1, rows.size());
        verify(decideService, never()).getPendingRecords(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("VIEW_ALL reads every pending request, not only the ones assigned to the viewer")
    void viewAllReadsEverything() {
        when(overtimeService.getAllPendingApprovals()).thenReturn(List.of(request(9, "12654", "PENDING")));

        var admin = new OvertimeApprovalQueueService.Viewer("ADMIN001", true, false);

        assertEquals(1, service.pending(window, admin).size());
        verify(overtimeService, never()).getPendingApprovals(eq("ADMIN001"));
    }

    @Test
    @DisplayName("requests outside the date window are left out")
    void dateWindow() {
        OvertimeResponse old = request(9, "12654", "PENDING");
        old.setOvertimeDate(DAY.minusDays(30));
        when(overtimeService.getPendingApprovals("ADMIN001")).thenReturn(List.of(old));

        assertTrue(service.pending(window, approver).isEmpty());
    }

    @Test
    @DisplayName("history: an approved correction with no overtime is hidden, a rejected one is kept")
    void historyHidesEmptyApprovals() {
        AttendanceDecideResponse approvedNothing = correction(1, "10187", "OT_ABOVE_THRESHOLD", 0);
        approvedNothing.setDecision("APPROVED");
        approvedNothing.setOtApprovalStatus("APPROVED");
        approvedNothing.setOtApprovedMins(0);
        approvedNothing.setDecidedOtMins(0);

        AttendanceDecideResponse rejected = correction(2, "10331", "OT_ABOVE_THRESHOLD", 0);
        rejected.setDecision("REJECTED");
        rejected.setOtApprovalStatus("REJECTED");

        when(decideService.getHistoryRecords(any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean()))
                .thenReturn(List.of(approvedNothing, rejected));

        List<OvertimeApprovalRowResponse> rows = service.history(window, approver);

        assertEquals(1, rows.size());
        assertEquals("REJECTED", rows.get(0).getStatus());
    }

    @Test
    @DisplayName("history: approved overtime shows the minutes the approver signed off")
    void historyShowsApprovedMinutes() {
        AttendanceDecideResponse approved = correction(1, "10187", "OT_ABOVE_THRESHOLD", 90);
        approved.setDecision("APPROVED");
        approved.setOtApprovalStatus("APPROVED");
        approved.setOtApprovedMins(60);
        when(decideService.getHistoryRecords(any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean()))
                .thenReturn(List.of(approved));

        List<OvertimeApprovalRowResponse> rows = service.history(window, approver);

        assertEquals(1, rows.size());
        assertEquals(60, rows.get(0).getOtMinutes());
        assertEquals("APPROVED", rows.get(0).getStatus());
    }
}
