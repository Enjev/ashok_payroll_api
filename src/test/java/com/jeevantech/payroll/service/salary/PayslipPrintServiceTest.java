package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.response.salary.PayslipPrintPlan;
import com.jeevantech.payroll.repository.salary.EmpPayslipRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("PayslipPrintService: grouping and ordering of a month's payslips")
class PayslipPrintServiceTest {

    @Mock
    private EmpPayslipRepository repository;

    @InjectMocks
    private PayslipPrintService service;

    private static Object[] row(long id, String empNo, String division, String category, String accommodation,
                                String status) {
        return new Object[]{id, empNo, "Name " + empNo, "Fitter", division, category, accommodation,
                new BigDecimal("26"), new BigDecimal("10000"), new BigDecimal("1000"), new BigDecimal("9000"), status};
    }

    private void rows(Object[]... rows) {
        List<Object[]> list = new ArrayList<>(List.of(rows));
        when(repository.printRows(eq("2026-11"), any(), any(), any(), any(), any(), any(), eq(""))).thenReturn(list);
    }

    private static PayslipPrintFilter filter(PayslipGrouping g, Set<String> groups) {
        return new PayslipPrintFilter("2026-11", g, null, null, null, null, null, null, null, groups);
    }

    @Test
    @DisplayName("groups by division, employee numbers in order inside each, Unassigned last")
    void groupsByDivisionInEmployeeOrder() {
        rows(row(1, "10347", "Weaving", "Worker", "Hostel", "PUBLISHED"),
                row(2, "9999", "Weaving", "Worker", "Hostel", "PUBLISHED"),
                row(3, "10001", "Spinning", "Staff", "Own", "PUBLISHED"),
                row(4, "10002", null, "Staff", null, "PUBLISHED"));

        PayslipPrintPlan plan = service.plan(filter(PayslipGrouping.DIVISION, null));

        assertEquals(List.of("Spinning", "Weaving", "Unassigned"),
                plan.groups().stream().map(PayslipPrintPlan.Group::name).toList());
        assertEquals(List.of("9999", "10347"),
                plan.groups().get(1).rows().stream().map(PayslipPrintPlan.Row::empNo).toList(),
                "9999 comes before 10347: numbers compare as numbers");
        assertEquals(4, plan.total());
        assertEquals("DIVISION", plan.grouping());
        assertEquals("November 2026", plan.payMonthLabel());
        assertEquals(new BigDecimal("18000"), plan.groups().get(1).netTotal());
    }

    @Test
    @DisplayName("can group by salary category or by accommodation instead")
    void groupsByCategoryAndAccommodation() {
        rows(row(1, "1", "A", "Worker", "Hostel", "PUBLISHED"),
                row(2, "2", "A", "Staff", "Own house", "PUBLISHED"),
                row(3, "3", "A", "Worker", "Hostel", "PUBLISHED"));

        assertEquals(List.of("Staff", "Worker"),
                service.plan(filter(PayslipGrouping.SALARY_CATEGORY, null)).groups().stream()
                        .map(PayslipPrintPlan.Group::name).toList());
        assertEquals(List.of("Hostel", "Own house"),
                service.plan(filter(PayslipGrouping.ACCOMMODATION, null)).groups().stream()
                        .map(PayslipPrintPlan.Group::name).toList());
    }

    @Test
    @DisplayName("payslips that are not published are left out and counted, never printed")
    void leavesOutUnpublishedAndCountsThem() {
        rows(row(1, "1", "A", "W", "H", "PUBLISHED"),
                row(2, "2", "A", "W", "H", "NEEDS_REVIEW"),
                row(3, "3", "A", "W", "H", "DRAFT"));

        PayslipPrintPlan plan = service.plan(filter(PayslipGrouping.DIVISION, null));

        assertEquals(1, plan.total());
        assertEquals(2, plan.excluded());
    }

    @Test
    @DisplayName("asking for specific groups keeps only those")
    void filtersToChosenGroups() {
        rows(row(1, "1", "Spinning", "W", "H", "PUBLISHED"),
                row(2, "2", "Weaving", "W", "H", "PUBLISHED"));

        PayslipPrintPlan plan = service.plan(filter(PayslipGrouping.DIVISION, Set.of("Weaving")));

        assertEquals(List.of("Weaving"), plan.groups().stream().map(PayslipPrintPlan.Group::name).toList());
        assertEquals(1, plan.total());
    }

    @Test
    @DisplayName("a bad pay month is refused")
    void rejectsBadMonth() {
        assertThrows(com.jeevantech.payroll.exception.ValidationException.class,
                () -> service.plan(new PayslipPrintFilter("November", PayslipGrouping.DIVISION, null, null, null,
                        null, null, null, null, null)));
    }

    @Test
    @DisplayName("group by defaults to division and rejects anything unknown")
    void parsesGrouping() {
        assertEquals(PayslipGrouping.DIVISION, PayslipGrouping.parse(null));
        assertEquals(PayslipGrouping.SALARY_CATEGORY, PayslipGrouping.parse("salary_category"));
        assertThrows(com.jeevantech.payroll.exception.ValidationException.class, () -> PayslipGrouping.parse("shift"));
    }
}
