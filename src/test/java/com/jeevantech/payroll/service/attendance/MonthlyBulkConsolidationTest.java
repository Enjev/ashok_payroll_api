package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterHolidayRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendMonthlySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpLeaveRequestRepository;
import com.jeevantech.payroll.service.system.JobRunService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Consolidating a whole month must not be undone by one employee who is already finalized.
 *
 * <p>On 29 September the bulk run consolidated 720 employees, skipped one finalized one, and then
 * rolled every one of them back: the method shared a single transaction with each employee's
 * consolidation, and the finalized guard's exception marked it rollback-only.
 */
@DisplayName("Monthly consolidation — one finalized employee does not undo the month")
class MonthlyBulkConsolidationTest {

    @Test
    @DisplayName("the bulk run holds no transaction of its own, so each employee commits separately")
    void theBulkRunIsNotOneTransaction() throws NoSuchMethodException {
        var method = MonthlyAttendanceConsolidationService.class
                .getMethod("consolidateAllActiveForMonth", int.class, int.class);
        assertThat(method.getAnnotation(Transactional.class))
                .as("a shared transaction is marked rollback-only by the first finalized employee")
                .isNull();
        assertThat(MonthlyAttendanceConsolidationService.class.getAnnotation(Transactional.class)).isNull();
    }

    @Test
    @DisplayName("a finalized employee is skipped and everyone else is still consolidated")
    void aFinalizedEmployeeIsSkipped() {
        EmpMasterRepository empRepo = mock(EmpMasterRepository.class);
        when(empRepo.findByStatus(eq("ACTIVE"), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(
                EmpMaster.builder().empNo("A").build(),
                EmpMaster.builder().empNo("FINAL").build(),
                EmpMaster.builder().empNo("B").build())));

        MonthlyAttendanceConsolidationService proxy = mock(MonthlyAttendanceConsolidationService.class);
        when(proxy.consolidateForEmployee(eq("FINAL"), anyInt(), anyInt()))
                .thenThrow(new ValidationException("already FINALIZED"));
        ApplicationContext ctx = mock(ApplicationContext.class);
        when(ctx.getBean(MonthlyAttendanceConsolidationService.class)).thenReturn(proxy);

        MonthlyAttendanceConsolidationService service = new MonthlyAttendanceConsolidationService(
                mock(EmpAttendDailySummaryRepository.class), mock(EmpAttendMonthlySummaryRepository.class),
                mock(EmpLeaveRequestRepository.class), empRepo, mock(MasterHolidayRepository.class),
                mock(PayrollRunRepository.class), ctx, mock(JobRunService.class), mock(ElLedgerService.class));

        assertThat(service.consolidateAllActiveForMonth(2026, 9)).isEqualTo(2);
        verify(proxy).consolidateForEmployee("A", 2026, 9);
        verify(proxy).consolidateForEmployee("B", 2026, 9);
    }
}
