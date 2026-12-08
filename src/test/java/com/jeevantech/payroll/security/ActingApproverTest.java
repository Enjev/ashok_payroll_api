package com.jeevantech.payroll.security;

import com.jeevantech.payroll.dto.request.employee.ResignationApprovalRequest;
import com.jeevantech.payroll.dto.request.tams.LeaveApprovalRequest;
import com.jeevantech.payroll.dto.request.tams.PermissionApprovalRequest;
import com.jeevantech.payroll.entity.employee.EmpExitDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.tams.EmpLeaveRequest;
import com.jeevantech.payroll.entity.tams.EmpPermission;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpExitDetailRepository;
import com.jeevantech.payroll.repository.tams.EmpLeaveRequestRepository;
import com.jeevantech.payroll.repository.tams.EmpPermissionRepository;
import com.jeevantech.payroll.service.attendance.LeaveRequestService;
import com.jeevantech.payroll.service.auth.PermissionService;
import com.jeevantech.payroll.service.employee.EmployeeExitService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ActingApproverTest {

    private static final String MANAGER = "M001";
    private static final String SOMEONE_ELSE = "E002";

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    private static void signInAs(String empNo) {
        UserPrincipal principal = new UserPrincipal(1, "user@example.test", "x", empNo, true, true, 1, List.of());
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    }

    /** A service with the given repository and every other dependency mocked. */
    private static <T> T service(Class<T> type, Object repository) throws Exception {
        var constructor = type.getDeclaredConstructors()[0];
        Object[] args = new Object[constructor.getParameterCount()];
        for (int i = 0; i < args.length; i++) {
            Class<?> wanted = constructor.getParameterTypes()[i];
            args[i] = wanted.isInstance(repository) ? repository : mock(wanted, RETURNS_DEFAULTS);
        }
        return type.cast(constructor.newInstance(args));
    }

    @Test
    @DisplayName("the signed-in employee is recorded, whether or not the request names them")
    void recordsTheCaller() {
        signInAs(MANAGER);

        assertThat(ActingApprover.empNo(MANAGER)).isEqualTo(MANAGER);
        assertThat(ActingApprover.empNo(null)).isEqualTo(MANAGER);
        assertThat(ActingApprover.empNo(" ")).isEqualTo(MANAGER);
        assertThatThrownBy(() -> ActingApprover.empNo(SOMEONE_ELSE)).isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("nobody signed in as an employee can decide anything")
    void refusesWithoutAnEmployee() {
        assertThatThrownBy(() -> ActingApprover.empNo(MANAGER)).isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("leave cannot be decided by naming the assigned manager")
    void leaveCannotBeDecidedAsTheManager() throws Exception {
        EmpLeaveRequestRepository repository = mock(EmpLeaveRequestRepository.class);
        EmpMaster manager = new EmpMaster();
        manager.setEmpNo(MANAGER);
        EmpLeaveRequest pending = new EmpLeaveRequest();
        pending.setStatus("PENDING");
        pending.setApprover(manager);
        when(repository.findByIdWithDetails(1L)).thenReturn(Optional.of(pending));
        LeaveRequestService service = service(LeaveRequestService.class, repository);
        LeaveApprovalRequest asManager = new LeaveApprovalRequest();
        asManager.setApproverEmpNo(MANAGER);
        signInAs(SOMEONE_ELSE);

        assertThatThrownBy(() -> service.approveLeave(1L, asManager))
                .isInstanceOf(ValidationException.class).hasMessageContaining("as yourself");
        assertThatThrownBy(() -> service.rejectLeave(1L, asManager))
                .isInstanceOf(ValidationException.class).hasMessageContaining("as yourself");
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("on-duty cannot be decided under another employee's number")
    void permissionCannotBeDecidedAsSomeoneElse() throws Exception {
        EmpPermissionRepository repository = mock(EmpPermissionRepository.class);
        EmpPermission pending = new EmpPermission();
        pending.setStatus("PENDING");
        when(repository.findById(1L)).thenReturn(Optional.of(pending));
        PermissionService service = service(PermissionService.class, repository);
        PermissionApprovalRequest asManager = new PermissionApprovalRequest();
        asManager.setApproverEmpNo(MANAGER);
        signInAs(SOMEONE_ELSE);

        assertThatThrownBy(() -> service.approvePermission(1L, asManager)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.rejectPermission(1L, asManager)).isInstanceOf(ValidationException.class);
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("a resignation cannot be decided under another employee's number")
    void resignationCannotBeDecidedAsSomeoneElse() throws Exception {
        EmpExitDetailRepository repository = mock(EmpExitDetailRepository.class);
        EmpExitDetail pending = new EmpExitDetail();
        pending.setStatus("PENDING_APPROVAL");
        when(repository.findById(1)).thenReturn(Optional.of(pending));
        EmployeeExitService service = service(EmployeeExitService.class, repository);
        ResignationApprovalRequest asManager = new ResignationApprovalRequest();
        asManager.setApproverEmpNo(MANAGER);
        signInAs(SOMEONE_ELSE);

        assertThatThrownBy(() -> service.approveResignation(1, asManager)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.rejectResignation(1, asManager)).isInstanceOf(ValidationException.class);
        verify(repository, never()).save(any());
    }
}
