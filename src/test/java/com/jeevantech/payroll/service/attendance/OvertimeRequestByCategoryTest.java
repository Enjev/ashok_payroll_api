package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.OvertimeApprovalRequest;
import com.jeevantech.payroll.dto.request.tams.OvertimeRequest;
import com.jeevantech.payroll.entity.employee.EmpExitDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpOvertime;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.repository.employee.EmpExitDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpReportingManagerRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.master.MasterRateMultiplierRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpOvertimeRepository;
import com.jeevantech.payroll.repository.tams.EmpShiftRosterRepository;
import com.jeevantech.payroll.service.attendance.OvertimeEligibilityPolicyFixtures.Emp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Overtime a Staff member asks for, or that sits in the Overtime Approvals queue, from 1 September 2026. */
@DisplayName("Overtime requests — not for a Staff or Trainee working day")
class OvertimeRequestByCategoryTest {

    private static final String STAFF = "11511";
    private static final LocalDate SEPT = LocalDate.of(2026, 9, 28);

    private EmpMasterRepository empRepository;
    private EmpOvertimeRepository overtimeRepository;
    private EmpAttendDailySummaryRepository summaryRepository;
    private EmpExitDetailRepository exitRepository;
    private OvertimeService service;

    @BeforeEach
    void setUp() {
        empRepository = mock(EmpMasterRepository.class);
        overtimeRepository = mock(EmpOvertimeRepository.class);
        summaryRepository = mock(EmpAttendDailySummaryRepository.class);
        exitRepository = mock(EmpExitDetailRepository.class);
        service = new OvertimeService(empRepository, mock(MasterBranchRepository.class), overtimeRepository,
                summaryRepository, mock(EmpJobDetailRepository.class), mock(EmpReportingManagerRepository.class),
                mock(AuthUserRepository.class), mock(MasterRateMultiplierRepository.class),
                mock(EmpShiftRosterRepository.class),
                OvertimeEligibilityPolicyFixtures.fromSeptember(Emp.staff(STAFF)),
                mock(AttendanceLockService.class), exitRepository);
        employeeIs("ACTIVE");
    }

    private void employeeIs(String status) {
        when(empRepository.findById(any())).thenAnswer(
                i -> Optional.of(EmpMaster.builder().empNo(i.getArgument(0)).status(status).build()));
    }

    private void leavesOn(LocalDate lastWorkingDay) {
        EmpExitDetail exit = new EmpExitDetail();
        exit.setLastWorkingDay(lastWorkingDay);
        when(exitRepository.findByEmployeeEmpNoAndStatus(STAFF, "APPROVED")).thenReturn(List.of(exit));
    }

    private void dayIs(String status) {
        when(summaryRepository.findByEmployeeEmpNoAndAttendDate(STAFF, SEPT)).thenReturn(Optional.of(
                EmpAttendDailySummary.builder().summaryId(1L).attendDate(SEPT).status(status).build()));
    }

    private static OvertimeRequest request() {
        return OvertimeRequest.builder().empNo(STAFF).branchCode("MAIN").overtimeDate(SEPT)
                .otStartTime(LocalTime.of(18, 0)).otEndTime(LocalTime.of(20, 0)).build();
    }

    @Test
    @DisplayName("a Staff member cannot apply for overtime on a working day")
    void staffCannotApply() {
        dayIs("PRESENT");

        assertThatThrownBy(() -> service.createOvertimeRequest(request()))
                .isInstanceOf(ValidationException.class)
                .hasMessage("Overtime is not applicable for the Staff salary category.");
        verify(overtimeRepository, never()).save(any());
    }

    @Test
    @DisplayName("overtime cannot be added for an Inactive employee")
    void inactiveEmployeeRefused() {
        employeeIs("INACTIVE");

        assertThatThrownBy(() -> service.createOvertimeRequest(request()))
                .isInstanceOf(ValidationException.class)
                .hasMessage("Overtime cannot be added: employee [11511] is not active (status: INACTIVE)");
        verify(overtimeRepository, never()).save(any());
    }

    @Test
    @DisplayName("overtime cannot be dated after the last working day")
    void afterLastWorkingDayRefused() {
        leavesOn(SEPT.minusDays(1));

        assertThatThrownBy(() -> service.createOvertimeRequest(request()))
                .isInstanceOf(ValidationException.class)
                .hasMessage("Overtime cannot be dated after the employee's last working day (27 Sep 2026).");
        verify(overtimeRepository, never()).save(any());
    }

    @Test
    @DisplayName("the last working day itself is not refused for the leaving date")
    void lastWorkingDayAllowed() {
        leavesOn(SEPT);
        dayIs("PRESENT");

        // Gets past the leaving-date check and stops at the Staff category rule.
        assertThatThrownBy(() -> service.createOvertimeRequest(request()))
                .hasMessage("Overtime is not applicable for the Staff salary category.");
    }

    @Test
    @DisplayName("a pending Staff request cannot be approved into pay (11511, 840 minutes)")
    void staffRequestCannotBeApproved() {
        dayIs("PRESENT");
        EmpOvertime pending = EmpOvertime.builder().overtimeId(6L).status("PENDING").otMinutes(840)
                .overtimeDate(SEPT).employee(EmpMaster.builder().empNo(STAFF).build())
                .source(EmpOvertime.SOURCE_ATTENDANCE_CORRECTION).build();
        when(overtimeRepository.findByIdWithDetails(6L)).thenReturn(Optional.of(pending));

        OvertimeApprovalRequest approval = new OvertimeApprovalRequest();
        approval.setApproverEmpNo("ADMIN001");

        assertThatThrownBy(() -> service.approveOvertime(6L, approval))
                .isInstanceOf(ValidationException.class);
        assertThat(pending.getStatus()).isEqualTo("PENDING");
    }
}
