package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.request.employee.EmployeeSearchCriteria;
import com.jeevantech.payroll.dto.response.employee.EmployeeSummaryResponse;
import com.jeevantech.payroll.dto.response.salary.AllowanceDeductionPreviewResponse;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCalculationSettingRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.service.employee.EmployeeService;
import com.jeevantech.payroll.service.salary.DeductionFilterService.Conditions;
import com.jeevantech.payroll.service.salary.DeductionFilterService.Facts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Deduction filters: working days since joining, and contracted salary")
class DeductionFilterServiceTest {

    private static final YearMonth DEC = YearMonth.of(2026, 12);

    private final EmpAttendDailySummaryRepository daily = mock(EmpAttendDailySummaryRepository.class);
    private final EmpSalaryAssignmentRepository salaries = mock(EmpSalaryAssignmentRepository.class);
    private final MasterCommonLookupRepository lookups = mock(MasterCommonLookupRepository.class);
    private final MasterSalaryCalculationSettingRepository settings = mock(MasterSalaryCalculationSettingRepository.class);
    private final EmployeeService employees = mock(EmployeeService.class);

    private final DeductionFilterService service = new DeductionFilterService(daily, salaries, lookups, settings);
    private final AllowanceDeductionPreviewService preview = new AllowanceDeductionPreviewService(
            null, employees, null, null, null, null, null, null, salaries, service);

    @BeforeEach
    void data() {
        MasterCommonLookup monthly = new MasterCommonLookup();
        monthly.setLookupId(70);
        monthly.setLookupValue("Monthly");
        MasterCommonLookup perDay = new MasterCommonLookup();
        perDay.setLookupId(71);
        perDay.setLookupValue("Daily");
        when(lookups.findByCategoryCode("SALARY_TYPE")).thenReturn(List.of(monthly, perDay));
        when(settings.findActiveByCategoryIdIn(anyList())).thenReturn(List.of());

        when(daily.countDaysByStatusSinceJoining(anyList(), any())).thenReturn(List.of(
                new Object[]{"NEW", "PRESENT", 9L}, new Object[]{"NEW", "HOLIDAY_WORKED", 1L},
                new Object[]{"NEW", "WEEK_OFF", 1L}, new Object[]{"NEW", "ABSENT", 2L},
                new Object[]{"OLD", "PRESENT", 40L}, new Object[]{"OLD", "HALF_DAY", 1L},
                new Object[]{"OLD", "HOLIDAY", 3L}));
        when(salaries.findSalariesInPeriod(anyList(), any(), any())).thenReturn(List.of(
                new Object[]{"NEW", new BigDecimal("550"), 2, 71},
                new Object[]{"OLD", new BigDecimal("18000"), 1, 70},
                new Object[]{"OLD", new BigDecimal("20000"), 1, 70}));
    }

    private static Conditions days(String min, String max) {
        return new Conditions(bd(min), bd(max), null, null);
    }

    private static BigDecimal bd(String v) {
        return v == null ? null : new BigDecimal(v);
    }

    private static boolean matches(Conditions c, String days, String salary) {
        return c.matches(new Facts(bd(days), bd(salary), null));
    }

    @Test
    @DisplayName("At most, at least and between all include their limits")
    void operators() {
        assertThat(matches(days(null, "10"), "10", null)).isTrue();
        assertThat(matches(days(null, "10"), "10.5", null)).isFalse();
        assertThat(matches(days("10", null), "10", null)).isTrue();
        assertThat(matches(days("10", null), "9.5", null)).isFalse();
        assertThat(matches(days("10", "40"), "10", null)).isTrue();
        assertThat(matches(days("10", "40"), "40.00", null)).isTrue();
        assertThat(matches(days("10", "40"), "40.5", null)).isFalse();
    }

    @Test
    @DisplayName("Both conditions must hold, and no salary never matches a salary condition")
    void combined() {
        Conditions both = new Conditions(null, bd("40"), bd("500"), null);
        assertThat(matches(both, "10", "550")).isTrue();
        assertThat(matches(both, "10", "499")).isFalse();
        assertThat(matches(both, "41", "550")).isFalse();
        assertThat(matches(both, "10", null)).isFalse();
        assertThat(matches(Conditions.NONE, "0", null)).isTrue();
    }

    @Test
    void badRangesAreRefused() {
        assertThatThrownBy(() -> days("40", "10")).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> days("-1", null)).isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("Present + holiday worked, half days as 0.5; latest salary of the month with its type")
    void facts() {
        Map<String, Facts> facts = service.factsFor(List.of("NEW", "OLD", "NONE"), DEC);

        assertThat(facts.get("NEW").workingDays()).isEqualByComparingTo("10");
        assertThat(facts.get("NEW").salaryType()).isEqualTo("DAILY");
        assertThat(facts.get("OLD").workingDays()).isEqualByComparingTo("40.5");
        assertThat(facts.get("OLD").salary()).isEqualByComparingTo("20000");
        assertThat(facts.get("OLD").salaryType()).isEqualTo("MONTHLY");
        assertThat(facts.get("NONE").workingDays()).isEqualByComparingTo("0");
        assertThat(facts.get("NONE").salary()).isNull();
        org.mockito.Mockito.verify(daily)
                .countDaysByStatusSinceJoining(List.of("NEW", "OLD", "NONE"), LocalDate.of(2026, 12, 31));
    }

    @Test
    @DisplayName("Conditions are applied before paging, so the total counts only matches")
    void candidatesFilterBeforePaging() {
        when(employees.searchEmployees(any(EmployeeSearchCriteria.class), any())).thenReturn(new PageImpl<>(List.of(
                EmployeeSummaryResponse.builder().empNo("OLD").build(),
                EmployeeSummaryResponse.builder().empNo("NEW").build())));

        Map<String, Object> body = preview.candidates(
                new EmployeeSearchCriteria(), PageRequest.of(0, 1), "2026-12", days(null, "10"));

        assertThat(body.get("totalElements")).isEqualTo(1L);
        @SuppressWarnings("unchecked")
        var rows = (List<AllowanceDeductionPreviewResponse>) body.get("content");
        assertThat(rows).extracting(AllowanceDeductionPreviewResponse::getEmpNo).containsExactly("NEW");
        assertThat(rows.get(0).getWorkingDays()).isEqualByComparingTo("10");
    }

    @Test
    @DisplayName("Calculated deductions (bus fee) take the same conditions, before paging")
    void previewFiltersBeforePaging() {
        var variables = mock(com.jeevantech.payroll.repository.master.MasterVariableRepository.class);
        var masters = mock(com.jeevantech.payroll.repository.employee.EmpMasterRepository.class);
        var monthly = mock(com.jeevantech.payroll.repository.tams.EmpAttendMonthlySummaryRepository.class);
        var travel = mock(com.jeevantech.payroll.repository.employee.EmpTravelDeductionAssignmentRepository.class);
        var service = new AllowanceDeductionPreviewService(
                variables, employees, masters, monthly, null, null, travel, daily, salaries, this.service);

        var busFee = new com.jeevantech.payroll.entity.master.MasterVariable();
        busFee.setVariableName("Bus Fee");
        when(variables.findById(5)).thenReturn(java.util.Optional.of(busFee));
        when(employees.searchEmployees(any(EmployeeSearchCriteria.class), any())).thenAnswer(i -> new PageImpl<>(List.of(
                EmployeeSummaryResponse.builder().empNo("OLD").build(),
                EmployeeSummaryResponse.builder().empNo("NEW").build())));
        when(salaries.findEmpNosWithFinalizedSalaryInPeriod(anyList(), any(), any())).thenReturn(List.of("OLD", "NEW"));

        var route = new com.jeevantech.payroll.entity.master.MasterTravelDeduction();
        route.setDeductionAmountPerDay(new BigDecimal("20"));
        List<com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary> months = new java.util.ArrayList<>();
        List<com.jeevantech.payroll.entity.employee.EmpTravelDeductionAssignment> routes = new java.util.ArrayList<>();
        for (String empNo : List.of("OLD", "NEW")) {
            var emp = new com.jeevantech.payroll.entity.employee.EmpMaster();
            emp.setEmpNo(empNo);
            months.add(com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary.builder()
                    .employee(emp).presentDays(BigDecimal.TEN).holidayWorkedDays(0).build());
            var a = new com.jeevantech.payroll.entity.employee.EmpTravelDeductionAssignment();
            a.setEmployee(emp);
            a.setTravelDeduction(route);
            a.setEffectiveFrom(LocalDate.of(2026, 1, 1));
            routes.add(a);
        }
        when(monthly.findByEmployeeEmpNoInAndYearAndMonth(anyList(), any(), any())).thenReturn(months);
        when(travel.findChargeableForPeriod(any(), any(), any(), any())).thenReturn(routes);

        var page = PageRequest.of(0, 1);
        assertThat(service.preview(new EmployeeSearchCriteria(), page, 5, "2026-12", Conditions.NONE)
                .get("totalElements")).isEqualTo(2L);
        Map<String, Object> body = service.preview(new EmployeeSearchCriteria(), page, 5, "2026-12",
                new Conditions(bd("40"), null, bd("20000"), null));

        assertThat(body.get("totalElements")).isEqualTo(1L);
        @SuppressWarnings("unchecked")
        var rows = (List<AllowanceDeductionPreviewResponse>) body.get("content");
        assertThat(rows).extracting(AllowanceDeductionPreviewResponse::getEmpNo).containsExactly("OLD");
    }
}
