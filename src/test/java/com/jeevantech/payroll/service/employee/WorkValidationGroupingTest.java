package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.response.employee.WorkValidationGroupedResponse;
import com.jeevantech.payroll.dto.response.employee.WorkValidationGroupedResponse.Group;
import com.jeevantech.payroll.dto.response.employee.WorkValidationResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Work validation - grouped Division > Department > Shift")
class WorkValidationGroupingTest {

    private static WorkValidationResponse row(String empNo, String date, String division, String department,
                                              String shift, String status, String performance) {
        return WorkValidationResponse.builder()
                .empNo(empNo).attendDate(date).division(division).department(department).shiftName(shift)
                .assignmentStatus(status).performance(performance).build();
    }

    private final List<WorkValidationResponse> rows = List.of(
            row("10", "2026-11-14", "Spinning", "Carding", "Shift-1", "Worked", "Better"),
            row("9", "2026-11-14", "Spinning", "Carding", "Shift-1", "Present - No Assignment", "-"),
            row("11", "2026-11-14", "Spinning", "Carding", "Shift-2", "Assigned - Absent", "-"),
            row("12", "2026-11-14", "Spinning", "Drawing", "Shift-1", "Worked", "Bad"),
            row("13", "2026-11-14", "Weaving", "Looms", "Shift-1", "Absent", "-"),
            row("14", "2026-11-14", "-", null, "Shift-1", "Worked", "Good"));

    @Test
    @DisplayName("nests the three levels with totals, Unassigned last")
    void nestsWithTotals() {
        WorkValidationGroupedResponse out = WorkValidationGrouping.group(rows);

        assertThat(out.getSummary().getTotal()).isEqualTo(6);
        assertThat(out.getGroups()).extracting(Group::getLabel).containsExactly("Spinning", "Weaving", "Unassigned");

        Group spinning = out.getGroups().get(0);
        assertThat(spinning.getLevel()).isEqualTo("DIVISION");
        assertThat(spinning.getStats().getTotal()).isEqualTo(4);
        assertThat(spinning.getStats().getWorked()).isEqualTo(2);
        assertThat(spinning.getStats().getPresentNoAssignment()).isEqualTo(1);
        assertThat(spinning.getStats().getAssignedAbsent()).isEqualTo(1);
        assertThat(spinning.getStats().getBetter()).isEqualTo(1);
        assertThat(spinning.getStats().getBad()).isEqualTo(1);

        Group carding = spinning.getChildren().get(0);
        assertThat(carding.getLevel()).isEqualTo("DEPARTMENT");
        assertThat(carding.getChildren()).extracting(Group::getLabel).containsExactly("Shift-1", "Shift-2");

        Group shift1 = carding.getChildren().get(0);
        assertThat(shift1.getLevel()).isEqualTo("SHIFT");
        assertThat(shift1.getChildren()).isNull();
        // 9 before 10, even though "10" sorts before "9" as text.
        assertThat(shift1.getRows()).extracting(WorkValidationResponse::getEmpNo).containsExactly("9", "10");
    }

    @Test
    @DisplayName("a row with no division or department sits under Unassigned")
    void unassigned() {
        Group last = WorkValidationGrouping.group(rows).getGroups().get(2);
        assertThat(last.getChildren().get(0).getLabel()).isEqualTo("Unassigned");
        assertThat(last.getStats().getGood()).isEqualTo(1);
    }

    @Test
    @DisplayName("no rows gives an empty tree, not an error")
    void empty() {
        WorkValidationGroupedResponse out = WorkValidationGrouping.group(List.of());
        assertThat(out.getGroups()).isEmpty();
        assertThat(out.getSummary().getTotal()).isZero();
    }
}
