package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.salary.bonus.*;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.BonusMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.entity.salary.EmpBonusCalculation;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.BonusMasterRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.salary.EmpBonusCalculationRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunEntryRepository;
import com.jeevantech.payroll.service.salary.impl.BonusCalculationServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BonusCalculationServiceTest {

    @Mock
    private EmpBonusCalculationRepository bonusCalculationRepository;

    @Mock
    private BonusMasterRepository bonusMasterRepository;

    @Mock
    private EmpMasterRepository empMasterRepository;

    @Mock
    private MasterCompanyRepository companyRepository;

    @Mock
    private PayrollRunEntryRepository payrollRunEntryRepository;

    @Mock
    private com.jeevantech.payroll.repository.salary.PayrollRunRepository payrollRunRepository;

    @Mock
    private org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate jdbc;

    @InjectMocks
    private BonusCalculationServiceImpl bonusCalculationService;

    private MasterCompany company;
    private EmpMaster employee;
    private MasterBranch branch;
    private MasterSalaryCategory salaryCategory;
    private BonusMaster bonusMaster;

    @BeforeEach
    void setUp() {
        company = MasterCompany.builder()
                .companyId(1)
                .companyName("Test Textiles Ltd")
                .build();

        branch = MasterBranch.builder()
                .branchId(10)
                .branchName("Unit 1")
                .company(company)
                .build();

        salaryCategory = MasterSalaryCategory.builder()
                .id(20)
                .categoryName("Worker")
                .build();

        MasterCommonLookup dept = MasterCommonLookup.builder()
                .lookupId(30)
                .lookupValue("Weaving")
                .build();

        MasterCommonLookup desig = MasterCommonLookup.builder()
                .lookupId(40)
                .lookupValue("Operator")
                .build();

        EmpJobDetail jobDetail = EmpJobDetail.builder()
                .branch(branch)
                .salaryCategory(salaryCategory)
                .department(dept)
                .designation(desig)
                .dateOfJoining(LocalDate.of(2022, 1, 1))
                .build();

        employee = EmpMaster.builder()
                .empNo("EMP100")
                .firstName("Ravi")
                .lastName("Kumar")
                .jobDetail(jobDetail)
                .build();

        bonusMaster = BonusMaster.builder()
                .id(1L)
                .branch(branch)
                .salaryCategory(salaryCategory)
                .fromMonth("2025-04")
                .toMonth("2026-03")
                .bonusPercentage(new BigDecimal("8.33"))
                .exGratia(new BigDecimal("1.67"))
                .build();
    }

    @Test
    @DisplayName("calculateOrSyncBonus should calculate 12-month earnings, worked days, bonus and ex-gratia amount")
    void testCalculateOrSyncBonus_Success() {
        BonusCalculationRequest request = BonusCalculationRequest.builder()
                .companyId(1)
                .calculationYear(2025)
                .empNos(List.of("EMP100"))
                .build();

        when(companyRepository.findById(1)).thenReturn(Optional.of(company));
        when(empMasterRepository.findActiveByCompanyIdForBonus(1)).thenReturn(List.of(employee));
        when(bonusMasterRepository.findByBranch_Company_CompanyId(1)).thenReturn(List.of(bonusMaster));
        when(bonusCalculationRepository.findByCompany_CompanyIdAndCalculationYear(1, 2025)).thenReturn(Collections.emptyList());

        // Mock earnings and worked days from payroll_run_entry
        // row structure: [empNo, payMonth, bonusEarning, grossEarning, workedDays, totalWorkedDays]
        List<Object[]> earningsData = new ArrayList<>();
        earningsData.add(new Object[]{"EMP100", "2025-04", new BigDecimal("10000.00"), new BigDecimal("10000.00"), new BigDecimal("26"), new BigDecimal("26")});
        earningsData.add(new Object[]{"EMP100", "2025-05", new BigDecimal("10000.00"), new BigDecimal("10000.00"), new BigDecimal("25"), new BigDecimal("25")});

        when(payrollRunEntryRepository.findEarningsByEmpNosAndPayMonths(anyList(), anyList())).thenReturn(earningsData);
        when(bonusCalculationRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));

        int result = bonusCalculationService.calculateOrSyncBonus(request);

        assertEquals(1, result);
        verify(bonusCalculationRepository).saveAll(argThat(list -> {
            List<EmpBonusCalculation> savedList = (List<EmpBonusCalculation>) list;
            assertEquals(1, savedList.size());
            EmpBonusCalculation rec = savedList.get(0);
            assertEquals("EMP100", rec.getEmployee().getEmpNo());
            assertEquals(new BigDecimal("10000.00"), rec.getMonth1Amount());
            assertEquals(new BigDecimal("10000.00"), rec.getMonth2Amount());
            assertEquals(new BigDecimal("20000.00"), rec.getTotalEarningSalary());
            assertEquals(new BigDecimal("51"), rec.getTotalWorkedDays());
            // Bonus: 20000 * 8.33% = 1666.00
            assertEquals(new BigDecimal("1666.00"), rec.getBonusAmount());
            // Ex-Gratia: 20000 * 1.67% = 334.00
            assertEquals(new BigDecimal("334.00"), rec.getExGratiaAmount());
            return true;
        }));
    }

    @Test
    @DisplayName("getBonusDetail should enrich detail response with monthly worked days from payrollRunEntryRepository")
    void testGetBonusDetail_EnrichWorkedDays() {
        EmpBonusCalculation entity = EmpBonusCalculation.builder()
                .id(50L)
                .employee(employee)
                .company(company)
                .calculationYear(2025)
                .fromMonth("2025-04")
                .toMonth("2026-03")
                .month1Name("2025-04")
                .month1Amount(new BigDecimal("10000"))
                .month2Name("2025-05")
                .month2Amount(new BigDecimal("12000"))
                .totalEarningSalary(new BigDecimal("22000"))
                .totalWorkedDays(BigDecimal.ZERO)
                .bonusPercentage(new BigDecimal("8.33"))
                .exGratiaPercentage(new BigDecimal("1.67"))
                .bonusAmount(new BigDecimal("1832.60"))
                .exGratiaAmount(new BigDecimal("367.40"))
                .status("PENDING")
                .isPaid(false)
                .build();

        when(bonusCalculationRepository.findWithDetailsById(50L)).thenReturn(Optional.of(entity));

        List<Object[]> rows = List.of(
                new Object[]{"EMP100", "2025-04", new BigDecimal("10000"), new BigDecimal("10000"), new BigDecimal("26"), new BigDecimal("26")},
                new Object[]{"EMP100", "2025-05", new BigDecimal("12000"), new BigDecimal("12000"), new BigDecimal("24"), new BigDecimal("24")}
        );
        when(payrollRunEntryRepository.findEarningsByEmpNosAndPayMonths(eq(List.of("EMP100")), anyList())).thenReturn(rows);

        BonusCalculationDetailResponse resp = bonusCalculationService.getBonusDetail(50L);

        assertNotNull(resp);
        assertEquals("EMP100", resp.getEmpNo());
        assertEquals("Ravi Kumar", resp.getEmpName());
        assertEquals(new BigDecimal("50"), resp.getTotalWorkedDays());
    }

    @Test
    @DisplayName("calculatePayout should set status to CALCULATED, isPaid to true, and paidAmount to bonus + ex-gratia")
    void testCalculatePayout() {
        BonusPayoutRequest request = BonusPayoutRequest.builder()
                .calculationYear(2025)
                .empNos(List.of("EMP100"))
                .build();

        EmpBonusCalculation record = EmpBonusCalculation.builder()
                .id(1L)
                .employee(employee)
                .company(company)
                .calculationYear(2025)
                .bonusAmount(new BigDecimal("1500.00"))
                .exGratiaAmount(new BigDecimal("300.00"))
                .status("PENDING")
                .isPaid(false)
                .build();

        when(bonusCalculationRepository.findByCalculationYearAndEmployee_EmpNoIn(2025, List.of("EMP100")))
                .thenReturn(List.of(record));
        when(bonusCalculationRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));

        List<BonusCalculationResponse> results = bonusCalculationService.calculatePayout(request);

        assertNotNull(results);
        assertEquals(1, results.size());
        assertEquals("CALCULATED", record.getStatus());
        assertTrue(record.getIsPaid());
        assertEquals(new BigDecimal("1800.00"), record.getPaidAmount());
        assertNotNull(record.getCalculationDate());
    }

    @Test
    @DisplayName("resetPayout should reset status to PENDING, isPaid to false, and paidAmount to 0")
    void testResetPayout() {
        BonusPayoutRequest request = BonusPayoutRequest.builder()
                .calculationYear(2025)
                .empNos(List.of("EMP100"))
                .build();

        EmpBonusCalculation record = EmpBonusCalculation.builder()
                .id(1L)
                .employee(employee)
                .company(company)
                .calculationYear(2025)
                .bonusAmount(new BigDecimal("1500.00"))
                .exGratiaAmount(new BigDecimal("300.00"))
                .paidAmount(new BigDecimal("1800.00"))
                .status("CALCULATED")
                .isPaid(true)
                .build();

        when(bonusCalculationRepository.findByCalculationYearAndEmployee_EmpNoIn(2025, List.of("EMP100")))
                .thenReturn(List.of(record));
        when(bonusCalculationRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));

        List<BonusCalculationResponse> results = bonusCalculationService.resetPayout(request);

        assertNotNull(results);
        assertEquals(1, results.size());
        assertEquals("PENDING", record.getStatus());
        assertFalse(record.getIsPaid());
        assertEquals(BigDecimal.ZERO, record.getPaidAmount());
        assertNull(record.getCalculationDate());
    }

    @Test
    @DisplayName("getCompanyBonusConfig should return configured from and to months from BonusMaster")
    void testGetCompanyBonusConfig() {
        when(companyRepository.findById(1)).thenReturn(Optional.of(company));
        when(bonusMasterRepository.findByBranch_Company_CompanyId(1)).thenReturn(List.of(bonusMaster));

        CompanyBonusConfigResponse config = bonusCalculationService.getCompanyBonusConfig(1, 2025);

        assertNotNull(config);
        assertEquals(1, config.getCompanyId());
        assertEquals("Test Textiles Ltd", config.getCompanyName());
        assertEquals("2025-04", config.getFromMonth());
        assertEquals("2026-03", config.getToMonth());
        assertTrue(config.isConfigured());
        assertEquals(12, config.getMonthNames().size());
        assertEquals("2025-04", config.getMonthNames().get(0));
        assertEquals("2026-03", config.getMonthNames().get(11));
    }

    @Test
    @DisplayName("getBonusList should return paged results without N+1 query overhead")
    void testGetBonusList_Paged() {
        EmpBonusCalculation record = EmpBonusCalculation.builder()
                .id(1L)
                .employee(employee)
                .company(company)
                .calculationYear(2025)
                .fromMonth("2025-04")
                .toMonth("2026-03")
                .totalEarningSalary(new BigDecimal("50000"))
                .status("PENDING")
                .isPaid(false)
                .build();

        Page<EmpBonusCalculation> page = new PageImpl<>(List.of(record), PageRequest.of(0, 10), 1);
        when(bonusCalculationRepository.findAll(any(Specification.class), any(PageRequest.class))).thenReturn(page);

        PagedResponse<BonusCalculationResponse> resp = bonusCalculationService.getBonusList(
                1, 2025, null, null, null, null, null, null, null, null, null, PageRequest.of(0, 10));

        assertNotNull(resp);
        assertEquals(1, resp.getTotalElements());
        assertEquals(1, resp.getContent().size());
        assertEquals("EMP100", resp.getContent().get(0).getEmpNo());
        assertEquals("Ravi Kumar", resp.getContent().get(0).getEmpName());
        assertEquals("Unit 1", resp.getContent().get(0).getBranchName());
    }

    @Test
    void testPayoutRefusedWhenThereIsNoBonusAmount() {
        BonusPayoutRequest request = BonusPayoutRequest.builder().calculationYear(2025).empNos(List.of("EMP100")).build();
        EmpBonusCalculation record = EmpBonusCalculation.builder().id(1L).employee(employee).company(company)
                .calculationYear(2025).bonusAmount(BigDecimal.ZERO).exGratiaAmount(BigDecimal.ZERO)
                .status("PENDING").isPaid(false).build();
        when(bonusCalculationRepository.findByCalculationYearAndEmployee_EmpNoIn(2025, List.of("EMP100")))
                .thenReturn(List.of(record));

        assertThrows(com.jeevantech.payroll.exception.ValidationException.class,
                () -> bonusCalculationService.calculatePayout(request));
        assertFalse(record.getIsPaid());
    }

    @Test
    void testPayoutRefusedWhenAlreadyPaid() {
        BonusPayoutRequest request = BonusPayoutRequest.builder().calculationYear(2025).empNos(List.of("EMP100")).build();
        EmpBonusCalculation record = EmpBonusCalculation.builder().id(1L).employee(employee).company(company)
                .calculationYear(2025).bonusAmount(new BigDecimal("1500.00")).exGratiaAmount(BigDecimal.ZERO)
                .status("CALCULATED").isPaid(true).build();
        when(bonusCalculationRepository.findByCalculationYearAndEmployee_EmpNoIn(2025, List.of("EMP100")))
                .thenReturn(List.of(record));

        assertThrows(com.jeevantech.payroll.exception.ValidationException.class,
                () -> bonusCalculationService.calculatePayout(request));
    }

    @Test
    void testSavedOpeningSalaryCannotBeChanged() {
        EmpBonusCalculation record = EmpBonusCalculation.builder().id(1L).employee(employee).company(company)
                .calculationYear(2025).openingEarningSalary(new BigDecimal("91002.00")).build();
        when(bonusCalculationRepository.findWithDetailsById(1L)).thenReturn(Optional.of(record));
        UpdateOpeningSalaryRequest req = new UpdateOpeningSalaryRequest();
        req.setOpeningEarningSalary(new BigDecimal("5000.00"));

        assertThrows(com.jeevantech.payroll.exception.ValidationException.class,
                () -> bonusCalculationService.updateOpeningSalary(1L, req));
        assertEquals(new BigDecimal("91002.00"), record.getOpeningEarningSalary());
        verify(bonusCalculationRepository, never()).save(any());
    }

    @Test
    void testOpeningSalaryRefusedForEmployeeWhoJoinedAfterTheOpeningMonth() {
        employee.getJobDetail().setDateOfJoining(LocalDate.of(2026, 9, 1));
        EmpBonusCalculation record = EmpBonusCalculation.builder().id(1L).employee(employee).company(company)
                .calculationYear(2026).openingEarningSalary(BigDecimal.ZERO).build();
        when(bonusCalculationRepository.findWithDetailsById(1L)).thenReturn(Optional.of(record));
        when(payrollRunRepository.findFirstPayMonth()).thenReturn("2026-08");
        UpdateOpeningSalaryRequest req = new UpdateOpeningSalaryRequest();
        req.setOpeningEarningSalary(new BigDecimal("5000.00"));

        assertThrows(com.jeevantech.payroll.exception.ValidationException.class,
                () -> bonusCalculationService.updateOpeningSalary(1L, req));
        verify(bonusCalculationRepository, never()).save(any());
    }

    @Test
    void testStatusMustBeOneOfTheKnownValues() {
        EmpBonusCalculation record = EmpBonusCalculation.builder().id(1L).employee(employee).company(company)
                .calculationYear(2025).status("PENDING").isPaid(false).build();
        when(bonusCalculationRepository.findWithDetailsById(1L)).thenReturn(java.util.Optional.of(record));
        com.jeevantech.payroll.dto.salary.bonus.UpdateBonusStatusRequest req =
                new com.jeevantech.payroll.dto.salary.bonus.UpdateBonusStatusRequest();
        req.setStatus("anything");

        assertThrows(com.jeevantech.payroll.exception.ValidationException.class,
                () -> bonusCalculationService.updateStatus(1L, req));
    }
}
