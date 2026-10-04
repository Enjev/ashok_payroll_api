package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.service.salary.engine.PayComponent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Mid-month salary revision - days are split between the old and the new assignment")
class SalaryAssignmentSplitTest {

    private static final LocalDate SEP_1 = LocalDate.of(2026, 9, 1);
    private static final LocalDate SEP_30 = LocalDate.of(2026, 9, 30);

    private static EmpSalaryAssignment assignment(String from, String to) {
        return EmpSalaryAssignment.builder()
                .effectiveDate(LocalDate.parse(from))
                .effectiveTo(to == null ? null : LocalDate.parse(to))
                .status("ACTIVE")
                .build();
    }

    private static PayComponent comp(int id, String name, String amount) {
        return new PayComponent(id, name, new BigDecimal(amount), id == 1, true);
    }

    @Test
    @DisplayName("a revision effective on the 16th gives 15 days on each salary, a 50/50 blend")
    void midMonthRevisionBlendsFiftyFifty() {
        EmpSalaryAssignment oldA = assignment("2026-01-01", "2026-09-15");
        EmpSalaryAssignment newA = assignment("2026-09-16", null);

        List<SalaryAssignmentSplit.Segment> seg = SalaryAssignmentSplit.segments(List.of(oldA, newA), SEP_1, SEP_30);

        assertEquals(2, seg.size());
        assertEquals(15, seg.get(0).days());
        assertEquals(15, seg.get(1).days());

        Map<EmpSalaryAssignment, List<PayComponent>> by = Map.of(
                oldA, List.of(comp(1, "Basic", "280"), comp(2, "HRA", "200")),
                newA, List.of(comp(1, "Basic", "350"), comp(2, "HRA", "250")));
        List<PayComponent> blended = SalaryAssignmentSplit.blend(seg, by::get);

        assertEquals(0, new BigDecimal("315").compareTo(blended.get(0).contractedAmount()), "Basic = (280+350)/2");
        assertEquals(0, new BigDecimal("225").compareTo(blended.get(1).contractedAmount()), "HRA = (200+250)/2");
        assertTrue(SalaryAssignmentSplit.note(seg).contains("50% of the month at the previous salary"));
        assertTrue(SalaryAssignmentSplit.note(seg).contains("from 2026-09-16"));
    }

    @Test
    @DisplayName("a revision on the 11th of a 30-day month weighs 10 days old and 20 days new")
    void uneven() {
        EmpSalaryAssignment oldA = assignment("2026-01-01", "2026-09-10");
        EmpSalaryAssignment newA = assignment("2026-09-11", null);
        var seg = SalaryAssignmentSplit.segments(List.of(oldA, newA), SEP_1, SEP_30);
        assertEquals(10, seg.get(0).days());
        assertEquals(20, seg.get(1).days());
        Map<EmpSalaryAssignment, List<PayComponent>> by = Map.of(
                oldA, List.of(comp(1, "Basic", "300")), newA, List.of(comp(1, "Basic", "600")));
        // (10*300 + 20*600) / 30 = 500
        assertEquals(0, new BigDecimal("500").compareTo(SalaryAssignmentSplit.blend(seg, by::get).get(0).contractedAmount()));
    }

    @Test
    @DisplayName("a component that exists only on the new assignment is paid for its share of the month")
    void newComponentGetsPartialShare() {
        EmpSalaryAssignment oldA = assignment("2026-01-01", "2026-09-15");
        EmpSalaryAssignment newA = assignment("2026-09-16", null);
        Map<EmpSalaryAssignment, List<PayComponent>> by = Map.of(
                oldA, List.of(comp(1, "Basic", "100")),
                newA, List.of(comp(1, "Basic", "100"), comp(3, "Special", "60")));
        var blended = SalaryAssignmentSplit.blend(SalaryAssignmentSplit.segments(List.of(oldA, newA), SEP_1, SEP_30), by::get);
        assertEquals(0, new BigDecimal("30").compareTo(blended.get(1).contractedAmount()), "60 for half the month = 30");
    }

    @Test
    @DisplayName("an assignment that starts after the month, or ended before it, is not used")
    void outsideAssignmentsIgnored() {
        EmpSalaryAssignment ended = assignment("2026-01-01", "2026-08-31");
        EmpSalaryAssignment current = assignment("2026-09-01", "2026-09-30");
        EmpSalaryAssignment future = assignment("2026-10-01", null);
        var seg = SalaryAssignmentSplit.segments(List.of(ended, current, future), SEP_1, SEP_30);
        assertEquals(1, seg.size());
        assertEquals(30, seg.get(0).days());
        assertEquals(current, seg.get(0).assignment());
    }

    @Test
    @DisplayName("only the employee's active window counts: a joiner on the 20th has 11 days, all on the revised salary")
    void midMonthJoinerBeforeRevisionWindow() {
        EmpSalaryAssignment oldA = assignment("2026-01-01", "2026-09-15");
        EmpSalaryAssignment newA = assignment("2026-09-16", null);
        var seg = SalaryAssignmentSplit.segments(List.of(oldA, newA), LocalDate.of(2026, 9, 20), SEP_30);
        assertEquals(1, seg.size(), "the old assignment ended before the joiner's window");
        assertEquals(newA, seg.get(0).assignment());
        assertEquals(11, seg.get(0).days());
    }

    @Test
    @DisplayName("a single assignment for the whole month is unchanged")
    void singleAssignmentNoSplit() {
        EmpSalaryAssignment only = assignment("2026-01-01", null);
        var seg = SalaryAssignmentSplit.segments(List.of(only), SEP_1, SEP_30);
        assertEquals(1, seg.size());
        Map<EmpSalaryAssignment, List<PayComponent>> by = Map.of(only, List.of(comp(1, "Basic", "280.50")));
        assertEquals(0, new BigDecimal("280.50").compareTo(SalaryAssignmentSplit.blend(seg, by::get).get(0).contractedAmount()));
    }
}
