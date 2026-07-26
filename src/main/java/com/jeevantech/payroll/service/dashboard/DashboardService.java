package com.jeevantech.payroll.service.dashboard;

import com.jeevantech.payroll.dto.response.dashboard.DashboardResponse;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private final EmpMasterRepository empMasterRepository;
    private final EntityManager entityManager;

    public DashboardResponse.Summary getSummary(String payMonth) {
        long totalEmployees = empMasterRepository.count();

        String jpql = "SELECT SUM(e.grossEarnings), SUM(e.workingDays), MAX(e.status) FROM EmpPayslip e WHERE e.payMonth = :payMonth";
        Query query = entityManager.createQuery(jpql);
        query.setParameter("payMonth", payMonth);

        Object[] result = (Object[]) query.getSingleResult();
        BigDecimal totalPayroll = result[0] != null ? (BigDecimal) result[0] : BigDecimal.ZERO;
        Long dutyProcessed = result[1] != null ? ((Number) result[1]).longValue() : 0L;
        String status = result[2] != null ? (String) result[2] : "Pending";

        return DashboardResponse.Summary.builder()
                .totalEmployees(totalEmployees)
                .totalPayrollAmount(totalPayroll)
                .dutyProcessedDays(dutyProcessed.intValue())
                .payrollStatus(status)
                .build();
    }

    @SuppressWarnings("unchecked")
    public List<DashboardResponse.ChartItem> getChartData(String payMonth) {
        // Query to sum up line amounts by type for the given month
        String jpql = "SELECT l.lineType, SUM(l.amount) " +
                "FROM EmpPayslipLine l " +
                "JOIN l.payslip p " +
                "WHERE p.payMonth = :payMonth " +
                "GROUP BY l.lineType";

        Query query = entityManager.createQuery(jpql);
        query.setParameter("payMonth", payMonth);

        List<Object[]> results = query.getResultList();

        BigDecimal fixedPay = BigDecimal.ZERO;
        BigDecimal allowances = BigDecimal.ZERO;
        BigDecimal deductions = BigDecimal.ZERO;
        BigDecimal overtime = BigDecimal.ZERO;

        for (Object[] row : results) {
            String type = (String) row[0];
            BigDecimal amount = (BigDecimal) row[1];
            if (amount == null) amount = BigDecimal.ZERO;

            if ("EARNING".equalsIgnoreCase(type)) {
                // Fixed pay could be basic + hra, but let's classify all earnings as Fixed Pay for now
                // Or if we have a way to distinguish allowances, but we'll put all under Fixed Pay
                fixedPay = fixedPay.add(amount);
            } else if ("DEDUCTION".equalsIgnoreCase(type)) {
                deductions = deductions.add(amount);
            } else if ("OVERTIME".equalsIgnoreCase(type)) {
                overtime = overtime.add(amount);
            }
        }

        // To match the UI requirements, we can split "Fixed Pay" and "Allowances"
        // Let's assume some query based on category or variableName
        String jpqlFixed = "SELECT SUM(l.amount) FROM EmpPayslipLine l JOIN l.payslip p WHERE p.payMonth = :payMonth AND l.lineType = 'EARNING' AND l.variableName IN ('Basic', 'DA', 'HRA')";
        Query queryFixed = entityManager.createQuery(jpqlFixed);
        queryFixed.setParameter("payMonth", payMonth);
        BigDecimal actualFixed = (BigDecimal) queryFixed.getSingleResult();
        if (actualFixed == null) actualFixed = BigDecimal.ZERO;

        allowances = fixedPay.subtract(actualFixed).max(BigDecimal.ZERO);
        fixedPay = actualFixed;

        List<DashboardResponse.ChartItem> chartData = new ArrayList<>();
        chartData.add(new DashboardResponse.ChartItem("Fixed Pay", fixedPay, "#3b82f6"));
        chartData.add(new DashboardResponse.ChartItem("Allowances", allowances, "#10b981"));
        chartData.add(new DashboardResponse.ChartItem("Deductions", deductions, "#f59e0b"));
        chartData.add(new DashboardResponse.ChartItem("Overtime", overtime, "#ef4444"));

        return chartData;
    }

    @SuppressWarnings("unchecked")
    public List<DashboardResponse.DeductionItem> getTopDeductions(String payMonth) {
        String jpql = "SELECT l.variableName, SUM(l.amount) as total " +
                "FROM EmpPayslipLine l " +
                "JOIN l.payslip p " +
                "WHERE p.payMonth = :payMonth AND l.lineType = 'DEDUCTION' " +
                "GROUP BY l.variableName " +
                "ORDER BY total DESC";

        Query query = entityManager.createQuery(jpql);
        query.setParameter("payMonth", payMonth);
        query.setMaxResults(4);

        List<Object[]> results = query.getResultList();
        List<DashboardResponse.DeductionItem> topDeductions = new ArrayList<>();
        for (Object[] row : results) {
            topDeductions.add(new DashboardResponse.DeductionItem((String) row[0], (BigDecimal) row[1]));
        }

        return topDeductions;
    }

    @SuppressWarnings("unchecked")
    public List<DashboardResponse.RecentRun> getRecentRuns() {
        String jpql = "SELECT p.payMonth, COUNT(p), SUM(p.grossEarnings), MAX(p.status) " +
                "FROM EmpPayslip p " +
                "GROUP BY p.payMonth " +
                "ORDER BY p.payMonth DESC";

        Query query = entityManager.createQuery(jpql);
        query.setMaxResults(5);

        List<Object[]> results = query.getResultList();
        List<DashboardResponse.RecentRun> runs = new ArrayList<>();

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("MMM yyyy");

        for (Object[] row : results) {
            String payMonth = (String) row[0]; // e.g. "2026-05"
            Long employees = ((Number) row[1]).longValue();
            BigDecimal amount = (BigDecimal) row[2];
            String status = (String) row[3];
            
            String formattedMonth = "";
            String date = "";
            if (payMonth != null && payMonth.length() >= 7) {
                LocalDate dt = LocalDate.parse(payMonth + "-01");
                formattedMonth = dt.format(formatter);
                date = dt.plusMonths(1).minusDays(1).format(DateTimeFormatter.ofPattern("dd MMM yyyy"));
            }

            runs.add(new DashboardResponse.RecentRun(formattedMonth, date, employees, amount, status));
        }

        return runs;
    }
}
