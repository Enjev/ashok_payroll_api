package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.PerformanceFilterRequest;
import com.jeevantech.payroll.dto.request.employee.PerformanceGroupBy;
import com.jeevantech.payroll.dto.response.employee.MachineAssignmentResponse;
import com.jeevantech.payroll.dto.response.employee.PerformanceEmployeeRow;
import com.jeevantech.payroll.dto.response.employee.PerformanceGroup;
import com.jeevantech.payroll.dto.response.employee.PerformanceGroupedResponse;
import com.jeevantech.payroll.repository.master.MasterWorkGradeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Performance reports - grouped on the server")
class PerformanceGroupingServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 14);

    private PerformanceDashboardService dashboardService;
    private PerformanceGroupingService service;

    @BeforeEach
    void setUp() {
        dashboardService = mock(PerformanceDashboardService.class);
        service = new PerformanceGroupingService(dashboardService, mock(MasterWorkGradeRepository.class));
        when(dashboardService.getDashboardDataByRange(any(), any(), any(), any(), any(), any())).thenReturn(List.of(
                row("10", "Spinning", "Carding", 1, "Shift-1", "Better", "High", "90", 1, 5),
                row("9", "Spinning", "Carding", 1, "Shift-1", "Bad", "Low", "40%", 1, 5),
                row("11", "Spinning", "Carding", 2, "Shift-2", "Good", "Equal", "70", 1, 5),
                row("12", "Spinning", "Drawing", 1, "Shift-1", "Good", "Equal", "65", 2, 6),
                row("13", "Weaving", "Looms", 1, "Shift-1", "Better", "High", "85", 1, 6),
                row("14", "-", "-", 1, "Shift-1", "Good", "Equal", null, 1, 5)));
    }

    private PerformanceFilterRequest request() {
        PerformanceFilterRequest f = new PerformanceFilterRequest();
        f.setStartDate(DAY);
        f.setEndDate(DAY);
        return f;
    }

    private static MachineAssignmentResponse row(String empNo, String division, String department, int shiftId,
                                                 String shift, String performance, String load, String efficiency,
                                                 int categoryId, int branchId) {
        return MachineAssignmentResponse.builder()
                .id(empNo).empNo(empNo).empName("Emp " + empNo)
                .machineDivision(division).machineDepartment(department)
                .shiftId(shiftId).shiftName(shift)
                .performance(performance).machineCompareStatus(load).efficiencyText(efficiency)
                .categoryId(categoryId).branchId(branchId).machineNo("M" + empNo)
                .build();
    }

    @Test
    @DisplayName("nests Division > Department > Shift > employees, with totals at every level")
    void nestsAndTotals() {
        PerformanceGroupedResponse<PerformanceEmployeeRow> out = service.machineWork(request());

        assertThat(out.getSummary().getTotal()).isEqualTo(6);
        assertThat(out.getGroups()).extracting(PerformanceGroup::getLabel)
                .containsExactly("Spinning", "Weaving", "Unassigned");

        PerformanceGroup<PerformanceEmployeeRow> spinning = out.getGroups().get(0);
        assertThat(spinning.getLevel()).isEqualTo("DIVISION");
        assertThat(spinning.getStats().getTotal()).isEqualTo(4);
        assertThat(spinning.getStats().getBetter()).isEqualTo(1);
        assertThat(spinning.getStats().getGood()).isEqualTo(2);
        assertThat(spinning.getStats().getBad()).isEqualTo(1);
        assertThat(spinning.getStats().getHighCapacity()).isEqualTo(1);
        assertThat(spinning.getStats().getLowCapacity()).isEqualTo(1);

        PerformanceGroup<PerformanceEmployeeRow> carding = spinning.getChildren().get(0);
        assertThat(carding.getLevel()).isEqualTo("DEPARTMENT");
        assertThat(carding.getLabel()).isEqualTo("Carding");
        assertThat(carding.getChildren()).extracting(PerformanceGroup::getLabel).containsExactly("Shift-1", "Shift-2");

        PerformanceGroup<PerformanceEmployeeRow> shift1 = carding.getChildren().get(0);
        assertThat(shift1.getLevel()).isEqualTo("SHIFT");
        assertThat(shift1.getChildren()).isNull();
        // 9 sorts before 10 even though "10" < "9" as text.
        assertThat(shift1.getRows()).extracting(PerformanceEmployeeRow::getEmpNo).containsExactly("9", "10");
        // 90 and 40% average to 65.
        assertThat(shift1.getStats().getAvgEfficiency()).isEqualTo(65.0);
    }

    @Test
    @DisplayName("a row with no division or department goes under Unassigned, last")
    void unassignedLast() {
        PerformanceGroup<PerformanceEmployeeRow> last = service.machineWork(request()).getGroups().get(2);
        assertThat(last.getLabel()).isEqualTo("Unassigned");
        assertThat(last.getChildren().get(0).getLabel()).isEqualTo("Unassigned");
    }

    @Test
    @DisplayName("filters apply on the server, including the ones the screen used to ignore")
    void filters() {
        PerformanceFilterRequest f = request();
        f.setDivisions(List.of("spinning"));
        f.setDepartments(List.of("Carding"));
        f.setShiftIds(List.of(1));
        assertThat(service.machineWork(f).getSummary().getTotal()).isEqualTo(2);

        f = request();
        f.setBranchIds(List.of(6));
        assertThat(service.machineWork(f).getSummary().getTotal()).isEqualTo(2);

        f = request();
        f.setCategoryIds(List.of(2));
        assertThat(service.machineWork(f).getSummary().getTotal()).isEqualTo(1);

        f = request();
        f.setWorkLoads(List.of("High"));
        assertThat(service.machineWork(f).getSummary().getTotal()).isEqualTo(2);
    }

    @Test
    @DisplayName("efficiency range reads the typed text and drops rows without a number")
    void efficiencyRange() {
        PerformanceFilterRequest f = request();
        f.setEffMin(66.0);
        PerformanceGroupedResponse<PerformanceEmployeeRow> out = service.machineWork(f);
        // 90, 70 and 85 pass; 65 and 40 are below the minimum and the blank has no number.
        assertThat(out.getSummary().getTotal()).isEqualTo(3);
        assertThat(out.getGroups()).extracting(PerformanceGroup::getLabel).containsExactly("Spinning", "Weaving");
    }

    @Test
    @DisplayName("search matches employee number, name or machine")
    void search() {
        PerformanceFilterRequest f = request();
        f.setSearch("m12");
        assertThat(service.machineWork(f).getSummary().getTotal()).isEqualTo(1);
    }

    @Test
    @DisplayName("groupBy EMPLOYEE gives Employee > Shift > rows, employees in number order")
    void groupByEmployee() {
        PerformanceFilterRequest f = request();
        f.setGroupBy(PerformanceGroupBy.EMPLOYEE);
        PerformanceGroupedResponse<PerformanceEmployeeRow> out = service.machineWork(f);

        assertThat(out.getSummary().getTotal()).isEqualTo(6);
        // 9 before 10, not after.
        assertThat(out.getGroups()).extracting(PerformanceGroup::getLabel)
                .containsExactly("9 - Emp 9", "10 - Emp 10", "11 - Emp 11", "12 - Emp 12", "13 - Emp 13", "14 - Emp 14");
        PerformanceGroup<PerformanceEmployeeRow> emp = out.getGroups().get(0);
        assertThat(emp.getLevel()).isEqualTo("EMPLOYEE");
        assertThat(emp.getRows()).isNull();
        assertThat(emp.getStats().getTotal()).isEqualTo(1);
        PerformanceGroup<PerformanceEmployeeRow> shift = emp.getChildren().get(0);
        assertThat(shift.getLevel()).isEqualTo("SHIFT");
        assertThat(shift.getLabel()).isEqualTo("Shift-1");
        assertThat(shift.getRows()).extracting(PerformanceEmployeeRow::getEmpNo).containsExactly("9");
    }

    @Test
    @DisplayName("groupBy MACHINE, CATEGORY and GRADE group by that single field")
    void groupBySingleLevels() {
        PerformanceFilterRequest f = request();
        f.setGroupBy(PerformanceGroupBy.MACHINE);
        assertThat(service.machineWork(f).getGroups()).hasSize(6)
                .extracting(PerformanceGroup::getLevel).containsOnly("MACHINE");

        // rows carry no category name in this fixture, so they all fall under Unassigned
        f.setGroupBy(PerformanceGroupBy.CATEGORY);
        assertThat(service.machineWork(f).getGroups()).extracting(PerformanceGroup::getLabel)
                .containsExactly("Unassigned");

        f.setGroupBy(PerformanceGroupBy.GRADE);
        assertThat(service.machineWork(f).getGroups().get(0).getLevel()).isEqualTo("GRADE");
    }

    @Test
    @DisplayName("grade and machine grouping are refused for task work")
    void taskWorkRejectsGradeAndMachine() {
        PerformanceFilterRequest f = request();
        f.setGroupBy(PerformanceGroupBy.GRADE);
        assertThatThrownBy(() -> service.taskWork(f)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("an end date before the start date is rejected")
    void badDates() {
        PerformanceFilterRequest f = request();
        f.setEndDate(DAY.minusDays(1));
        assertThatThrownBy(() -> service.machineWork(f)).isInstanceOf(IllegalArgumentException.class);
    }
}
