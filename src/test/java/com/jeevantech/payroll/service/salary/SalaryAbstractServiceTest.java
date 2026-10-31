package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.response.salary.SalaryAbstractResponse;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.salary.EmpPayslipRepository;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SalaryAbstractServiceTest {

    @Mock EmpPayslipRepository payslipRepository;
    @Mock MasterCompanyRepository companyRepository;
    @InjectMocks SalaryAbstractService service;

    private static BigDecimal d(String v) { return new BigDecimal(v); }

    /**
     * (group, count, gross, totalDed, net, pfEmp, esiEmp, pfEmployerCost, esiEmployer, edli, admin,
     * epf, eps)
     */
    private static Object[] header(String group, long count, String gross, String net, String pfEmp,
                                   String esiEmp, String pfCost, String esiEr, String edli,
                                   String admin, String epf, String eps) {
        return new Object[]{group, count, d(gross), d("0"), d(net), d(pfEmp), d(esiEmp), d(pfCost),
                d(esiEr), d(edli), d(admin), d(epf), d(eps)};
    }

    private static Object[] line(String group, String type, String name, String amount) {
        return new Object[]{group, type, name, d(amount)};
    }

    private void stubDivision(List<Object[]> headers, List<Object[]> lines) {
        when(payslipRepository.abstractHeaderByDivision("2026-09", null, null, null, null)).thenReturn(headers);
        when(payslipRepository.abstractLinesByDivision("2026-09", null, null, null, null)).thenReturn(lines);
        when(companyRepository.findAll()).thenReturn(List.of());
    }

    @Test
    void bucketsLinesIntoTheFixedColumnsAndComputesGrossAndCost() {
        // payslip gross 10,000 = 8,000 salary + 500 attendance incentive + 1,500 production incentive
        stubDivision(
                List.<Object[]>of(header("WEAVING", 2, "10000", "7000", "960", "75", "1300", "325",
                        "50", "50", "320", "700")),
                List.<Object[]>of(
                        line("WEAVING", "EARNING", "Basic", "4000"),
                        line("WEAVING", "EARNING", "DA", "2000"),
                        line("WEAVING", "EARNING", "HRA", "1000"),
                        line("WEAVING", "EARNING", "WA", "400"),
                        line("WEAVING", "EARNING", "SI", "600"),
                        line("WEAVING", "EARNING", "Attendance Incentive", "500"),
                        line("WEAVING", "EARNING", "Production Incentive", "1500"),
                        line("WEAVING", "DEDUCTION", "PF", "960"),
                        line("WEAVING", "DEDUCTION", "ESI", "75"),
                        line("WEAVING", "DEDUCTION", "Mess Fee", "300"),
                        line("WEAVING", "DEDUCTION", "Travel Deduction", "200"),
                        line("WEAVING", "DEDUCTION", "Advance", "400"),
                        line("WEAVING", "DEDUCTION", "T D S", "100")));

        SalaryAbstractResponse r = service.build("2026-09", SalaryAbstractService.GroupBy.DIVISION);

        SalaryAbstractResponse.Row row = r.getRows().get(0);
        assertEquals(0, d("8000").compareTo(row.getGrossSalary()));      // excludes incentives
        assertEquals(0, d("500").compareTo(row.getAttendanceIncentive()));
        assertEquals(0, d("1500").compareTo(row.getOtherIncentive()));
        assertEquals(0, d("300").compareTo(row.getMess()));
        assertEquals(0, d("200").compareTo(row.getBus()));                // Travel Deduction -> Bus
        assertEquals(0, d("400").compareTo(row.getAdvance()));
        assertEquals(0, d("100").compareTo(row.getOtherDedn()));          // PF/ESI excluded
        assertEquals(0, d("960").compareTo(row.getPfEmployee()));
        // Employer PF is EPF + EPS (the bare 12%), not the 1,300 employer cost.
        assertEquals(0, d("1020").compareTo(row.getPfEmployer()));
        // CTC = 8000 + 500 + 1500 + 1020 + 325
        assertEquals(0, d("11345").compareTo(row.getCostToCompany()));
        assertFalse(r.isHasLineTotalMismatch());
    }

    @Test
    void employerPfFallsBackToCostMinusEdliAndAdminWhenSplitIsMissing() {
        stubDivision(
                List.<Object[]>of(header("OFFICE", 1, "1000", "900", "0", "0", "130", "0",
                        "5", "5", "0", "0")),
                List.<Object[]>of(line("OFFICE", "EARNING", "Basic", "1000")));

        SalaryAbstractResponse r = service.build("2026-09", SalaryAbstractService.GroupBy.DIVISION);

        assertEquals(0, d("120").compareTo(r.getRows().get(0).getPfEmployer()));
    }

    @Test
    void totalsSumTheRowsAndMismatchIsFlagged() {
        stubDivision(
                List.<Object[]>of(
                        header("A", 1, "1000", "900", "0", "0", "0", "0", "0", "0", "0", "0"),
                        header("B", 1, "5000", "4500", "0", "0", "0", "0", "0", "0", "0", "0")),
                List.<Object[]>of(
                        line("A", "EARNING", "Basic", "1000"),
                        // B's lines add to 2,000 against a payslip gross of 5,000: a missing line.
                        line("B", "EARNING", "Basic", "2000")));

        SalaryAbstractResponse r = service.build("2026-09", SalaryAbstractService.GroupBy.DIVISION);

        assertEquals(2, r.getGrandTotal().getEmployeeCount());
        assertEquals(0, d("3000").compareTo(r.getGrandTotal().getBasic()));
        assertEquals(0, d("3000").compareTo(r.getGrandTotal().getGrossSalary()));
        assertTrue(r.isHasLineTotalMismatch());
    }

    @Test
    void designationGroupingUsesTheDesignationQueries() {
        when(payslipRepository.abstractHeaderByDesignation("2026-09", null, null, null, null))
                .thenReturn(List.of());
        when(payslipRepository.abstractLinesByDesignation("2026-09", null, null, null, null))
                .thenReturn(List.of());
        when(companyRepository.findAll()).thenReturn(List.of());

        SalaryAbstractResponse r = service.build("2026-09", SalaryAbstractService.GroupBy.DESIGNATION);

        assertEquals("DESIGNATION", r.getGroupBy());
        verify(payslipRepository).abstractHeaderByDesignation("2026-09", null, null, null, null);
    }
}
