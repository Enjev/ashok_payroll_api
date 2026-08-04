package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.request.salary.PayrollRunRequest;
import com.jeevantech.payroll.dto.response.salary.PayrollRunResponse;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.salary.PayrollRun;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.PayrollRunStateException;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.BenefitsNormsRepository;
import com.jeevantech.payroll.repository.salary.EmpPayslipRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunEntryRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.YearMonth;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PayrollRunServiceTest {

    @Mock
    private PayrollRunRepository payrollRunRepository;
    @Mock
    private PayrollRunEntryRepository payrollRunEntryRepository;
    @Mock
    private EmpMasterRepository empMasterRepository;
    @Mock
    private AuthUserRepository authUserRepository;
    @Mock
    private BenefitsNormsRepository benefitsNormsRepository;
    @Mock
    private SalaryCalculationService salaryCalculationService;
    @Mock
    private EmpPayslipRepository payslipRepository;

    @InjectMocks
    private PayrollRunService payrollRunService;

    private PayrollRunRequest request;
    private AuthUser authUser;

    @BeforeEach
    void setUp() {
        request = new PayrollRunRequest();
        request.setPayMonth(YearMonth.of(2026, 8));
        request.setRunType("REGULAR");

        authUser = new AuthUser();
        authUser.setUsername("admin");
    }

    @Test
    void createRun_ThrowsException_WhenActiveRunExists() {
        PayrollRun existingRun = new PayrollRun();
        existingRun.setStatus("DRAFT");
        existingRun.setPayMonth(request.getPayMonth());
        existingRun.setRunType(request.getRunType());

        when(payrollRunRepository.findByPayMonthAndRunType(request.getPayMonth(), request.getRunType()))
                .thenReturn(Optional.of(existingRun));

        assertThrows(DuplicateResourceException.class, () -> 
                payrollRunService.createRun(request, "admin"));
        
        verify(payrollRunRepository, never()).save(any());
    }

    @Test
    void createRun_Succeeds_WhenPreviousRunIsReverted() {
        PayrollRun revertedRun = new PayrollRun();
        revertedRun.setStatus("REVERTED");
        
        when(payrollRunRepository.findByPayMonthAndRunType(request.getPayMonth(), request.getRunType()))
                .thenReturn(Optional.of(revertedRun));
        
        when(authUserRepository.findByEmployee_EmpNo("admin")).thenReturn(Optional.of(authUser));
        
        PayrollRun savedRun = new PayrollRun();
        savedRun.setId(1L);
        savedRun.setStatus("DRAFT");
        when(payrollRunRepository.save(any(PayrollRun.class))).thenReturn(savedRun);

        PayrollRunResponse response = payrollRunService.createRun(request, "admin");

        assertNotNull(response);
        assertEquals("DRAFT", response.getStatus());
        verify(payrollRunRepository).save(any(PayrollRun.class));
    }

    @Test
    void revertRun_ThrowsException_WhenStatusNotRevertible() {
        PayrollRun run = new PayrollRun();
        run.setId(1L);
        run.setStatus("PUBLISHED"); // Assuming PUBLISHED cannot be reverted

        when(payrollRunRepository.findById(1L)).thenReturn(Optional.of(run));

        assertThrows(PayrollRunStateException.class, () -> 
                payrollRunService.revertRun(1L, "admin"));
    }
}
