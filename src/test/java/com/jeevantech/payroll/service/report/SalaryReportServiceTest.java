package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.SalaryReportResponse;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.salary.EmpPayslipRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunEntryRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SalaryReportServiceTest {

    @Mock EmpPayslipRepository payslipRepository;
    @Mock PayrollRunEntryRepository entryRepository;
    @Mock MasterCompanyRepository companyRepository;
    @Mock com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository assignmentRepository;
    @InjectMocks SalaryReportService service;

    private static BigDecimal d(String v) { return new BigDecimal(v); }

    /** (id, empNo, name, category, paid, holidayWorked, lop, gross, pf, esi, net) */
    private static Object[] header(long id, String empNo, String paid, String gross, String pf,
                                   String esi, String net) {
        return new Object[]{id, empNo, "NAME " + empNo, "STAFF", d(paid), d("1"), d("0"),
                d(gross), d(pf), d(esi), d(net), d("2")};
    }

    private static Object[] line(long id, String type, String name, String amount) {
        return new Object[]{id, type, name, d(amount)};
    }

    private void stubPublished(List<Object[]> headers, List<Object[]> lines) {
        when(payslipRepository.salaryReportHeaders(anyString(), isNull(), isNull(), isNull(), isNull(),
                isNull(), anyString())).thenReturn(headers);
        when(payslipRepository.salaryReportLines(anyString(), isNull(), isNull(), isNull(), isNull(),
                isNull(), anyString())).thenReturn(lines);
        when(companyRepository.findAll()).thenReturn(List.of());
    }

    @Test
    void splitsComponentsAndKeepsPfEsiOutOfDedn() {
        stubPublished(
                List.<Object[]>of(header(1, "100", "26", "20000", "1800", "150", "16000")),
                List.<Object[]>of(
                        line(1, "EARNING", "Basic", "10000"),
                        line(1, "EARNING", "DA", "5000"),
                        line(1, "EARNING", "HRA", "2000"),
                        line(1, "EARNING", "Special Incentive", "1000"),
                        line(1, "EARNING", "WA", "500"),
                        line(1, "EARNING", "Attendance Incentive", "1500"),
                        line(1, "DEDUCTION", "PF", "1800"),
                        line(1, "DEDUCTION", "ESI", "150"),
                        line(1, "DEDUCTION", "Advance", "2050")));
        when(entryRepository.salaryReportDraftHeaders(anyString(), any(), any(), any(), any(), any(),
                anyString())).thenReturn(List.of());

        SalaryReportResponse r = service.build("2026-09", null, null, null, null, null, null);

        SalaryReportResponse.Row row = r.getRows().get(0);
        assertEquals(0, d("10000").compareTo(row.getBasic()));
        assertEquals(0, d("5000").compareTo(row.getDa()));
        assertEquals(0, d("2000").compareTo(row.getHra()));
        assertEquals(0, d("1000").compareTo(row.getSpecialInc()));
        assertEquals(0, d("500").compareTo(row.getWa()));
        assertEquals(0, d("1500").compareTo(row.getOtherInc()));
        assertEquals(0, d("2050").compareTo(row.getDedn()));
        assertEquals(0, d("1800").compareTo(row.getPf()));
        assertFalse(r.isHasDraft());
    }

    @Test
    void draftRowsAreAddedOnlyForEmployeesWithoutAPayslipAndFlagTheReport() {
        stubPublished(
                List.<Object[]>of(header(1, "100", "26", "1000", "0", "0", "1000")),
                List.<Object[]>of());
        when(entryRepository.salaryReportDraftHeaders(anyString(), any(), any(), any(), any(), any(),
                anyString())).thenReturn(List.<Object[]>of(
                header(7, "100", "20", "999", "0", "0", "999"),   // already published - ignored
                header(8, "200", "25", "2000", "0", "0", "2000")));
        when(entryRepository.salaryReportDraftLines(anyString(), any(), any(), any(), any(), any(),
                anyString())).thenReturn(List.of());

        SalaryReportResponse r = service.build("2026-09", null, null, null, null, null, null);

        assertEquals(2, r.getRows().size());
        assertFalse(r.getRows().get(0).isDraft());
        assertTrue(r.getRows().get(1).isDraft());
        assertEquals("200", r.getRows().get(1).getEmpNo());
        assertTrue(r.isHasDraft());
        assertEquals(0, d("3000").compareTo(r.getTotal().getGrossPay()));
    }

    @Test
    void wagesComeFromTheAssignmentInForceAndAreDailyForWorkers() {
        stubPublished(
                List.<Object[]>of(header(1, "100", "26", "15600", "0", "0", "15600")),
                List.<Object[]>of());
        when(entryRepository.salaryReportDraftHeaders(anyString(), any(), any(), any(), any(), any(),
                anyString())).thenReturn(List.of());

        var emp = com.jeevantech.payroll.entity.employee.EmpMaster.builder().empNo("100").build();
        var worker = new com.jeevantech.payroll.entity.master.MasterSalaryCategory();
        worker.setCategoryName("Worker");
        var assignment = new com.jeevantech.payroll.entity.salary.EmpSalaryAssignment();
        assignment.setEmployee(emp);
        assignment.setSalaryCategory(worker);
        var earning = new com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable();
        earning.setCalculatedAmount(d("600"));
        var deduction = new com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable();
        var deductionVar = new com.jeevantech.payroll.entity.master.MasterVariable();
        deductionVar.setType(2);
        deduction.setVariable(deductionVar);
        deduction.setCalculatedAmount(d("50"));
        assignment.setVariables(List.of(earning, deduction));
        when(assignmentRepository.findActiveOverlappingPeriod(any(), anyString(), any(), any()))
                .thenReturn(List.of(assignment));

        SalaryReportResponse r = service.build("2026-09", null, null, null, null, null, null);

        SalaryReportResponse.Row row = r.getRows().get(0);
        assertEquals(0, d("600").compareTo(row.getWages()));   // deduction variable is not a wage
        assertEquals("day", row.getWageBasis());
    }
}
