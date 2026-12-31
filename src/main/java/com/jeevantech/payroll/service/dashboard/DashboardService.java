package com.jeevantech.payroll.service.dashboard;

import com.jeevantech.payroll.dto.response.dashboard.DashboardAnalyticsResponse;
import com.jeevantech.payroll.dto.response.dashboard.DashboardAnalyticsResponse.CardAnalyticsData;
import com.jeevantech.payroll.dto.response.dashboard.DashboardAnalyticsResponse.DistributionItem;
import com.jeevantech.payroll.dto.response.dashboard.DashboardResponse;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import lombok.RequiredArgsConstructor;
import com.jeevantech.payroll.dto.response.dashboard.DivisionWorkAnalyticsResponse;
import com.jeevantech.payroll.dto.response.dashboard.ShiftManpowerAnalyticsResponse;
import com.jeevantech.payroll.dto.response.dashboard.RecruitmentAlertResponse;
import com.jeevantech.payroll.dto.response.dashboard.TurnoverComparisonResponse;
import com.jeevantech.payroll.entity.employee.EmpExitDetail;
import com.jeevantech.payroll.repository.employee.EmpExitDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import java.time.YearMonth;

import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.master.RequiredManPower;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import com.jeevantech.payroll.repository.master.RequiredManPowerRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;

import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMachineAssignment;
import com.jeevantech.payroll.entity.employee.EmpWorkGradeAssignment;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterWorkGrade;
import com.jeevantech.payroll.repository.employee.EmpMachineAssignmentRepository;
import com.jeevantech.payroll.repository.employee.EmpWorkGradeAssignmentRepository;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterWorkGradeRepository;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class DashboardService {

    private final EmpMasterRepository empMasterRepository;
    private final EntityManager entityManager;
    private final MasterCommonLookupRepository lookupRepository;
    private final EmpMachineAssignmentRepository assignmentRepository;
    private final EmpWorkGradeAssignmentRepository gradeAssignmentRepository;
    private final MasterWorkGradeRepository masterWorkGradeRepository;
    private final MasterBranchRepository branchRepository;
    private final MasterShiftRepository shiftRepository;
    private final RequiredManPowerRepository requiredManPowerRepository;
    private final EmpAttendDailySummaryRepository attendDailySummaryRepository;
    private final com.jeevantech.payroll.repository.tams.EmpOvertimeRepository empOvertimeRepository;
    private final EmpJobDetailRepository empJobDetailRepository;
    private final com.jeevantech.payroll.service.employee.TaskPerformanceService taskPerformanceService;
    private final EmpExitDetailRepository empExitDetailRepository;




    private static final String[] PALETTE = {
            "#3b82f6", "#10b981", "#f59e0b", "#8b5cf6", "#ec4899",
            "#06b6d4", "#f97316", "#14b8a6", "#6366f1", "#84cc16",
            "#e11d48", "#0284c7", "#a855f7", "#d97706", "#059669"
    };

    public DashboardResponse.Summary getSummary(String payMonth) {
        long totalEmployees = empMasterRepository.countActive();
        long totalActiveWorkers = empMasterRepository.countActiveWorkers();

        String jpql = "SELECT SUM(e.grossEarnings), SUM(e.workingDays), MAX(e.status) FROM EmpPayslip e WHERE e.payMonth = :payMonth";
        Query query = entityManager.createQuery(jpql);
        query.setParameter("payMonth", payMonth);

        Object[] result = (Object[]) query.getSingleResult();
        BigDecimal totalPayroll = result[0] != null ? (BigDecimal) result[0] : BigDecimal.ZERO;
        Long dutyProcessed = result[1] != null ? ((Number) result[1]).longValue() : 0L;
        String status = result[2] != null ? (String) result[2] : "Pending";

        return DashboardResponse.Summary.builder()
                .totalEmployees(totalEmployees)
                .totalActiveWorkers(totalActiveWorkers)
                .totalPayrollAmount(totalPayroll)
                .dutyProcessedDays(dutyProcessed.intValue())
                .payrollStatus(status)
                .build();
    }

    @SuppressWarnings("unchecked")
    public List<DashboardResponse.ChartItem> getChartData(String payMonth) {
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
                fixedPay = fixedPay.add(amount);
            } else if ("DEDUCTION".equalsIgnoreCase(type)) {
                deductions = deductions.add(amount);
            } else if ("OVERTIME".equalsIgnoreCase(type)) {
                overtime = overtime.add(amount);
            }
        }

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
            String payMonth = (String) row[0];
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

    // =========================================================================
    // 8 NEW DASHBOARD ANALYTICS CARDS (DYNAMIC METRICS & GROUPINGS)
    // =========================================================================

    public LocalDate resolveReferenceDate(String dateStr) {
        if (dateStr != null && !dateStr.trim().isEmpty()) {
            try {
                return LocalDate.parse(dateStr.trim());
            } catch (Exception ignored) {
                try {
                    java.time.YearMonth ym = java.time.YearMonth.parse(dateStr.trim());
                    java.time.YearMonth currentYm = java.time.YearMonth.now();
                    if (ym.equals(currentYm)) {
                        return LocalDate.now().minusDays(1);
                    } else if (ym.isBefore(currentYm)) {
                        return ym.atEndOfMonth();
                    } else {
                        return LocalDate.now().minusDays(1);
                    }
                } catch (Exception ignored2) {}
            }
        }
        LocalDate yesterday = LocalDate.now().minusDays(1);
        try {
            Query query = entityManager.createNativeQuery(
                    "SELECT MAX(attend_date) FROM emp_attend_daily_summary WHERE attend_date <= :cutoffDate"
            );
            query.setParameter("cutoffDate", java.sql.Date.valueOf(yesterday));
            Object maxDateObj = query.getSingleResult();
            if (maxDateObj != null) {
                if (maxDateObj instanceof java.sql.Date) {
                    return ((java.sql.Date) maxDateObj).toLocalDate();
                } else if (maxDateObj instanceof LocalDate) {
                    return (LocalDate) maxDateObj;
                } else {
                    return LocalDate.parse(maxDateObj.toString());
                }
            }
        } catch (Exception e) {
            log.warn("Could not query MAX(attend_date): {}", e.getMessage());
        }
        return yesterday;
    }

    public String normalizeDimension(String dimension) {
        if (dimension == null || dimension.trim().isEmpty()) {
            return "gender";
        }
        String dim = dimension.trim().toLowerCase()
                .replace(" wise", "")
                .replace("-wise", "")
                .replace(" ", "_")
                .replace("-", "_");

        switch (dim) {
            case "branch":
            case "division":
            case "department":
            case "salary_category":
            case "salarycategory":
            case "mother_tongue":
            case "mothertongue":
            case "accommodation":
            case "marital_status":
            case "maritalstatus":
                return dim.equals("salarycategory") ? "salary_category" :
                       dim.equals("mothertongue") ? "mother_tongue" :
                       dim.equals("maritalstatus") ? "marital_status" : dim;
            case "gender":
            default:
                return "gender";
        }
    }

    private String getDimensionExpression(String normalizedDim) {
        switch (normalizedDim) {
            case "branch":
                return "COALESCE(NULLIF(TRIM(b.branch_name), ''), 'Unassigned')";
            case "division":
                return "COALESCE(NULLIF(TRIM(div.lookup_value), ''), 'Unassigned')";
            case "department":
                return "COALESCE(NULLIF(TRIM(dept.lookup_value), ''), 'Unassigned')";
            case "salary_category":
                return "COALESCE(NULLIF(TRIM(sc.category_name), ''), 'Unassigned')";
            case "mother_tongue":
                return "COALESCE(NULLIF(TRIM(mt.lookup_value), ''), 'Unspecified')";
            case "accommodation":
                return "COALESCE(NULLIF(TRIM(acc.lookup_value), ''), 'Unassigned')";
            case "marital_status":
                return "COALESCE(NULLIF(TRIM(e.marital_status), ''), 'Unspecified')";
            case "gender":
            default:
                return "COALESCE(NULLIF(TRIM(e.gender), ''), 'Unspecified')";
        }
    }

    public static String getCardTitle(String cardKey) {
        switch (cardKey) {
            case "total_employee":
                return "Total Employee";
            case "present_previous_day":
                return "Present Employee on Previous Day";
            case "absent_previous_day":
                return "Absent Employee on Previous Day";
            case "week_off_leave_previous_day":
                return "Week Off & Leave Employee on Previous Day";
            case "continuous_absent_5":
                return "Total Employee - Continuous Absent > 5 Days";
            case "continuous_absent_3":
                return "Continuous Absent Employee > 3 Days";
            case "continuous_leave_3":
                return "Continuous Leave Employee > 3 Days";
            case "continuous_absent_10":
                return "Continuous Absent Employee > 10 Days";
            default:
                return cardKey;
        }
    }

    @Transactional(readOnly = true)
    public DashboardAnalyticsResponse getAnalyticsAll(String dimension, String dateStr) {
        String normalizedDim = normalizeDimension(dimension);
        LocalDate refDate = resolveReferenceDate(dateStr);

        Map<String, CardAnalyticsData> cards = new LinkedHashMap<>();
        String[] cardKeys = {
                "total_employee",
                "present_previous_day",
                "absent_previous_day",
                "week_off_leave_previous_day",
                "continuous_absent_5",
                "continuous_absent_3",
                "continuous_leave_3",
                "continuous_absent_10"
        };

        for (String cardKey : cardKeys) {
            cards.put(cardKey, computeCardAnalytics(cardKey, normalizedDim, refDate));
        }

        return DashboardAnalyticsResponse.builder()
                .referenceDate(refDate)
                .dimension(normalizedDim)
                .cards(cards)
                .build();
    }

    @Transactional(readOnly = true)
    public CardAnalyticsData getCardAnalytics(String cardKey, String dimension, String dateStr) {
        String normalizedDim = normalizeDimension(dimension);
        LocalDate refDate = resolveReferenceDate(dateStr);
        return computeCardAnalytics(cardKey, normalizedDim, refDate);
    }

    @SuppressWarnings("unchecked")
    private CardAnalyticsData computeCardAnalytics(String cardKey, String normalizedDim, LocalDate refDate) {
        String dimExpr = getDimensionExpression(normalizedDim);
        String title = getCardTitle(cardKey);

        String sql;
        boolean hasDateParam = true;

        switch (cardKey) {
            case "total_employee":
                hasDateParam = false;
                sql = "SELECT " + dimExpr + " AS label, COUNT(DISTINCT e.emp_no) AS cnt " +
                        "FROM emp_master e " +
                        "LEFT JOIN emp_job_detail j ON e.emp_no = j.emp_no " +
                        "LEFT JOIN master_branch b ON j.branch_id = b.branch_id " +
                        "LEFT JOIN master_common_lookup div ON j.division_fk = div.lookup_id " +
                        "LEFT JOIN master_common_lookup dept ON j.department_fk = dept.lookup_id " +
                        "LEFT JOIN master_salary_category sc ON j.salary_category_fk = sc.id " +
                        "LEFT JOIN master_common_lookup mt ON e.mother_tongue_fk = mt.lookup_id " +
                        "LEFT JOIN master_common_lookup acc ON j.accommodation_fk = acc.lookup_id " +
                        "WHERE e.status = 'ACTIVE' OR e.status IS NULL " +
                        "GROUP BY " + dimExpr + " " +
                        "ORDER BY cnt DESC";
                break;

            case "present_previous_day":
                sql = "SELECT " + dimExpr + " AS label, COUNT(DISTINCT e.emp_no) AS cnt " +
                        "FROM emp_attend_daily_summary s " +
                        "JOIN emp_master e ON s.emp_no = e.emp_no " +
                        "LEFT JOIN emp_job_detail j ON e.emp_no = j.emp_no " +
                        "LEFT JOIN master_branch b ON j.branch_id = b.branch_id " +
                        "LEFT JOIN master_common_lookup div ON j.division_fk = div.lookup_id " +
                        "LEFT JOIN master_common_lookup dept ON j.department_fk = dept.lookup_id " +
                        "LEFT JOIN master_salary_category sc ON j.salary_category_fk = sc.id " +
                        "LEFT JOIN master_common_lookup mt ON e.mother_tongue_fk = mt.lookup_id " +
                        "LEFT JOIN master_common_lookup acc ON j.accommodation_fk = acc.lookup_id " +
                        "WHERE s.attend_date = :refDate AND s.status IN ('PRESENT', 'HALF_DAY') " +
                        "GROUP BY " + dimExpr + " " +
                        "ORDER BY cnt DESC";
                break;

            case "absent_previous_day":
                sql = "SELECT " + dimExpr + " AS label, COUNT(DISTINCT e.emp_no) AS cnt " +
                        "FROM emp_attend_daily_summary s " +
                        "JOIN emp_master e ON s.emp_no = e.emp_no " +
                        "LEFT JOIN emp_job_detail j ON e.emp_no = j.emp_no " +
                        "LEFT JOIN master_branch b ON j.branch_id = b.branch_id " +
                        "LEFT JOIN master_common_lookup div ON j.division_fk = div.lookup_id " +
                        "LEFT JOIN master_common_lookup dept ON j.department_fk = dept.lookup_id " +
                        "LEFT JOIN master_salary_category sc ON j.salary_category_fk = sc.id " +
                        "LEFT JOIN master_common_lookup mt ON e.mother_tongue_fk = mt.lookup_id " +
                        "LEFT JOIN master_common_lookup acc ON j.accommodation_fk = acc.lookup_id " +
                        "WHERE s.attend_date = :refDate AND s.status = 'ABSENT' " +
                        "GROUP BY " + dimExpr + " " +
                        "ORDER BY cnt DESC";
                break;

            case "week_off_leave_previous_day":
                sql = "SELECT " + dimExpr + " AS label, COUNT(DISTINCT e.emp_no) AS cnt " +
                        "FROM emp_attend_daily_summary s " +
                        "JOIN emp_master e ON s.emp_no = e.emp_no " +
                        "LEFT JOIN emp_job_detail j ON e.emp_no = j.emp_no " +
                        "LEFT JOIN master_branch b ON j.branch_id = b.branch_id " +
                        "LEFT JOIN master_common_lookup div ON j.division_fk = div.lookup_id " +
                        "LEFT JOIN master_common_lookup dept ON j.department_fk = dept.lookup_id " +
                        "LEFT JOIN master_salary_category sc ON j.salary_category_fk = sc.id " +
                        "LEFT JOIN master_common_lookup mt ON e.mother_tongue_fk = mt.lookup_id " +
                        "LEFT JOIN master_common_lookup acc ON j.accommodation_fk = acc.lookup_id " +
                        "WHERE s.attend_date = :refDate AND s.status IN ('WEEK_OFF', 'LEAVE') " +
                        "GROUP BY " + dimExpr + " " +
                        "ORDER BY cnt DESC";
                break;

            case "continuous_absent_5":
                sql = "WITH non_target AS (" +
                        "    SELECT emp_no, MAX(attend_date) AS last_date " +
                        "    FROM emp_attend_daily_summary " +
                        "    WHERE attend_date <= :refDate AND status != 'ABSENT' " +
                        "    GROUP BY emp_no" +
                        "), " +
                        "streaks AS (" +
                        "    SELECT s.emp_no " +
                        "    FROM emp_attend_daily_summary s " +
                        "    LEFT JOIN non_target nt ON s.emp_no = nt.emp_no " +
                        "    WHERE s.attend_date <= :refDate " +
                        "      AND s.status = 'ABSENT' " +
                        "      AND (nt.last_date IS NULL OR s.attend_date > nt.last_date) " +
                        "    GROUP BY s.emp_no " +
                        "    HAVING COUNT(*) > 5" +
                        ") " +
                        "SELECT " + dimExpr + " AS label, COUNT(DISTINCT e.emp_no) AS cnt " +
                        "FROM streaks st " +
                        "JOIN emp_master e ON st.emp_no = e.emp_no " +
                        "LEFT JOIN emp_job_detail j ON e.emp_no = j.emp_no " +
                        "LEFT JOIN master_branch b ON j.branch_id = b.branch_id " +
                        "LEFT JOIN master_common_lookup div ON j.division_fk = div.lookup_id " +
                        "LEFT JOIN master_common_lookup dept ON j.department_fk = dept.lookup_id " +
                        "LEFT JOIN master_salary_category sc ON j.salary_category_fk = sc.id " +
                        "LEFT JOIN master_common_lookup mt ON e.mother_tongue_fk = mt.lookup_id " +
                        "LEFT JOIN master_common_lookup acc ON j.accommodation_fk = acc.lookup_id " +
                        "WHERE (e.status = 'ACTIVE' OR e.status IS NULL) " +
                        "GROUP BY " + dimExpr + " " +
                        "ORDER BY cnt DESC";
                break;

            case "continuous_absent_3":
                sql = "WITH non_target AS (" +
                        "    SELECT emp_no, MAX(attend_date) AS last_date " +
                        "    FROM emp_attend_daily_summary " +
                        "    WHERE attend_date <= :refDate AND status != 'ABSENT' " +
                        "    GROUP BY emp_no" +
                        "), " +
                        "streaks AS (" +
                        "    SELECT s.emp_no " +
                        "    FROM emp_attend_daily_summary s " +
                        "    LEFT JOIN non_target nt ON s.emp_no = nt.emp_no " +
                        "    WHERE s.attend_date <= :refDate " +
                        "      AND s.status = 'ABSENT' " +
                        "      AND (nt.last_date IS NULL OR s.attend_date > nt.last_date) " +
                        "    GROUP BY s.emp_no " +
                        "    HAVING COUNT(*) > 3" +
                        ") " +
                        "SELECT " + dimExpr + " AS label, COUNT(DISTINCT e.emp_no) AS cnt " +
                        "FROM streaks st " +
                        "JOIN emp_master e ON st.emp_no = e.emp_no " +
                        "LEFT JOIN emp_job_detail j ON e.emp_no = j.emp_no " +
                        "LEFT JOIN master_branch b ON j.branch_id = b.branch_id " +
                        "LEFT JOIN master_common_lookup div ON j.division_fk = div.lookup_id " +
                        "LEFT JOIN master_common_lookup dept ON j.department_fk = dept.lookup_id " +
                        "LEFT JOIN master_salary_category sc ON j.salary_category_fk = sc.id " +
                        "LEFT JOIN master_common_lookup mt ON e.mother_tongue_fk = mt.lookup_id " +
                        "LEFT JOIN master_common_lookup acc ON j.accommodation_fk = acc.lookup_id " +
                        "WHERE (e.status = 'ACTIVE' OR e.status IS NULL) " +
                        "GROUP BY " + dimExpr + " " +
                        "ORDER BY cnt DESC";
                break;

            case "continuous_leave_3":
                sql = "WITH non_target AS (" +
                        "    SELECT emp_no, MAX(attend_date) AS last_date " +
                        "    FROM emp_attend_daily_summary " +
                        "    WHERE attend_date <= :refDate AND status != 'LEAVE' " +
                        "    GROUP BY emp_no" +
                        "), " +
                        "streaks AS (" +
                        "    SELECT s.emp_no " +
                        "    FROM emp_attend_daily_summary s " +
                        "    LEFT JOIN non_target nt ON s.emp_no = nt.emp_no " +
                        "    WHERE s.attend_date <= :refDate " +
                        "      AND s.status = 'LEAVE' " +
                        "      AND (nt.last_date IS NULL OR s.attend_date > nt.last_date) " +
                        "    GROUP BY s.emp_no " +
                        "    HAVING COUNT(*) > 3" +
                        ") " +
                        "SELECT " + dimExpr + " AS label, COUNT(DISTINCT e.emp_no) AS cnt " +
                        "FROM streaks st " +
                        "JOIN emp_master e ON st.emp_no = e.emp_no " +
                        "LEFT JOIN emp_job_detail j ON e.emp_no = j.emp_no " +
                        "LEFT JOIN master_branch b ON j.branch_id = b.branch_id " +
                        "LEFT JOIN master_common_lookup div ON j.division_fk = div.lookup_id " +
                        "LEFT JOIN master_common_lookup dept ON j.department_fk = dept.lookup_id " +
                        "LEFT JOIN master_salary_category sc ON j.salary_category_fk = sc.id " +
                        "LEFT JOIN master_common_lookup mt ON e.mother_tongue_fk = mt.lookup_id " +
                        "LEFT JOIN master_common_lookup acc ON j.accommodation_fk = acc.lookup_id " +
                        "WHERE (e.status = 'ACTIVE' OR e.status IS NULL) " +
                        "GROUP BY " + dimExpr + " " +
                        "ORDER BY cnt DESC";
                break;

            case "continuous_absent_10":
                sql = "WITH non_target AS (" +
                        "    SELECT emp_no, MAX(attend_date) AS last_date " +
                        "    FROM emp_attend_daily_summary " +
                        "    WHERE attend_date <= :refDate AND status != 'ABSENT' " +
                        "    GROUP BY emp_no" +
                        "), " +
                        "streaks AS (" +
                        "    SELECT s.emp_no " +
                        "    FROM emp_attend_daily_summary s " +
                        "    LEFT JOIN non_target nt ON s.emp_no = nt.emp_no " +
                        "    WHERE s.attend_date <= :refDate " +
                        "      AND s.status = 'ABSENT' " +
                        "      AND (nt.last_date IS NULL OR s.attend_date > nt.last_date) " +
                        "    GROUP BY s.emp_no " +
                        "    HAVING COUNT(*) > 10" +
                        ") " +
                        "SELECT " + dimExpr + " AS label, COUNT(DISTINCT e.emp_no) AS cnt " +
                        "FROM streaks st " +
                        "JOIN emp_master e ON st.emp_no = e.emp_no " +
                        "LEFT JOIN emp_job_detail j ON e.emp_no = j.emp_no " +
                        "LEFT JOIN master_branch b ON j.branch_id = b.branch_id " +
                        "LEFT JOIN master_common_lookup div ON j.division_fk = div.lookup_id " +
                        "LEFT JOIN master_common_lookup dept ON j.department_fk = dept.lookup_id " +
                        "LEFT JOIN master_salary_category sc ON j.salary_category_fk = sc.id " +
                        "LEFT JOIN master_common_lookup mt ON e.mother_tongue_fk = mt.lookup_id " +
                        "LEFT JOIN master_common_lookup acc ON j.accommodation_fk = acc.lookup_id " +
                        "WHERE (e.status = 'ACTIVE' OR e.status IS NULL) " +
                        "GROUP BY " + dimExpr + " " +
                        "ORDER BY cnt DESC";
                break;

            default:
                return CardAnalyticsData.builder()
                        .cardKey(cardKey)
                        .title(title)
                        .totalCount(0)
                        .dimension(normalizedDim)
                        .items(Collections.emptyList())
                        .build();
        }

        try {
            Query query = entityManager.createNativeQuery(sql);
            if (hasDateParam) {
                query.setParameter("refDate", refDate);
            }

            List<Object[]> rows = query.getResultList();
            long totalCount = 0;
            for (Object[] row : rows) {
                if (row != null && row.length > 1 && row[1] != null) {
                    totalCount += ((Number) row[1]).longValue();
                }
            }

            List<DistributionItem> items = new ArrayList<>();
            int colorIdx = 0;
            for (Object[] row : rows) {
                if (row == null || row.length < 2) continue;
                String label = row[0] != null ? row[0].toString().trim() : "Unspecified";
                if (label.isEmpty()) label = "Unspecified";
                long count = row[1] != null ? ((Number) row[1]).longValue() : 0L;
                double pct = totalCount > 0 ? Math.round(((double) count / totalCount * 1000.0)) / 10.0 : 0.0;
                String color = PALETTE[colorIdx % PALETTE.length];
                colorIdx++;

                items.add(DistributionItem.builder()
                        .label(label)
                        .count(count)
                        .percentage(pct)
                        .color(color)
                        .build());
            }

            return CardAnalyticsData.builder()
                    .cardKey(cardKey)
                    .title(title)
                    .totalCount(totalCount)
                    .dimension(normalizedDim)
                    .items(items)
                    .build();

        } catch (Exception e) {
            log.error("Error computing analytics for card {} with dim {}: {}", cardKey, normalizedDim, e.getMessage(), e);
            return CardAnalyticsData.builder()
                    .cardKey(cardKey)
                    .title(title)
                    .totalCount(0)
                    .dimension(normalizedDim)
                    .items(Collections.emptyList())
                    .build();
        }
    }

    @Transactional(readOnly = true)
    public DivisionWorkAnalyticsResponse getDivisionWorkAnalytics(String period, Integer divisionId, String salaryCategory) {
        return getDivisionWorkAnalytics(period, divisionId, salaryCategory, null, null);
    }

    @Transactional(readOnly = true)
    public DivisionWorkAnalyticsResponse getDivisionWorkAnalytics(
            String period, Integer divisionId, String salaryCategory, LocalDate customStartDate, LocalDate customEndDate) {
        // 1. Determine date range
        LocalDate today = LocalDate.now();
        LocalDate startDate;
        LocalDate endDate = today;

        String normalizedPeriod = (period != null) ? period.trim().toLowerCase() : "previous_day";
        if (customStartDate != null && customEndDate != null) {
            startDate = customStartDate;
            endDate = customEndDate;
        } else if (customStartDate != null) {
            if ("custom_year".equalsIgnoreCase(normalizedPeriod)) {
                startDate = customStartDate.withDayOfYear(1);
                endDate = customStartDate.withDayOfYear(customStartDate.lengthOfYear());
            } else if ("custom_month".equalsIgnoreCase(normalizedPeriod)) {
                startDate = customStartDate.withDayOfMonth(1);
                endDate = customStartDate.withDayOfMonth(customStartDate.lengthOfMonth());
            } else {
                startDate = customStartDate;
                endDate = customStartDate;
            }
        } else if ("current_month".equalsIgnoreCase(normalizedPeriod) || "custom_month".equalsIgnoreCase(normalizedPeriod)) {
            startDate = today.withDayOfMonth(1);
            endDate = today.withDayOfMonth(today.lengthOfMonth());
        } else if ("current_year".equalsIgnoreCase(normalizedPeriod) || "custom_year".equalsIgnoreCase(normalizedPeriod)) {
            startDate = today.withDayOfYear(1);
            endDate = today.withDayOfYear(today.lengthOfYear());
        } else if ("custom_date".equalsIgnoreCase(normalizedPeriod)) {
            startDate = today;
            endDate = today;
        } else {
            startDate = today.minusDays(1);
            endDate = startDate;
            normalizedPeriod = "previous_day";
        }

        // 2. Fetch all active divisions from master_common_lookup
        List<MasterCommonLookup> activeDivisions = lookupRepository.findByCategoryCodeAndIsActive("DIV", true);
        long totalDivisions = activeDivisions.size();

        List<DivisionWorkAnalyticsResponse.DivisionInfo> divisionInfos = activeDivisions.stream()
                .map(d -> new DivisionWorkAnalyticsResponse.DivisionInfo(d.getLookupId(), d.getLookupValue()))
                .sorted(Comparator.comparing(DivisionWorkAnalyticsResponse.DivisionInfo::getName))
                .collect(Collectors.toList());

        String selectedDivisionName = null;
        if (divisionId != null) {
            for (MasterCommonLookup d : activeDivisions) {
                if (d.getLookupId().equals(divisionId)) {
                    selectedDivisionName = d.getLookupValue();
                    break;
                }
            }
        }

        // 3. Query assignments between startDate and endDate
        List<EmpMachineAssignment> assignments = assignmentRepository.findAllAssignmentsBetween(startDate, endDate);

        // Preload active grade assignments for employees involved
        List<String> empNos = assignments.stream()
                .map(EmpMachineAssignment::getEmpNo)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());

        // Resolve every grade this report touches (assigned and employees' active grades) in ONE
        // query that also fetches division, department and capacities, so nothing below triggers a
        // lazy load per assignment or per grade.
        Map<String, Integer> empActiveGradeIds = new HashMap<>();
        if (!empNos.isEmpty()) {
            for (EmpWorkGradeAssignment ga : gradeAssignmentRepository.findAllByEmployee_EmpNoInAndStatus(empNos, "ACTIVE")) {
                if (ga.getEmployee() != null && ga.getWorkGrade() != null) {
                    empActiveGradeIds.putIfAbsent(ga.getEmployee().getEmpNo(), ga.getWorkGrade().getWorkGradeId());
                }
            }
        }
        Set<Integer> neededGradeIds = assignments.stream()
                .map(EmpMachineAssignment::getWorkGradeId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(HashSet::new));
        neededGradeIds.addAll(empActiveGradeIds.values());

        Map<Integer, MasterWorkGrade> workGradeMap = new HashMap<>();
        if (!neededGradeIds.isEmpty()) {
            masterWorkGradeRepository.findAllByIdWithCapacities(neededGradeIds)
                    .forEach(wg -> workGradeMap.put(wg.getWorkGradeId(), wg));
        }
        Map<String, MasterWorkGrade> empActiveGradeMap = new HashMap<>();
        empActiveGradeIds.forEach((emp, gid) -> {
            MasterWorkGrade wg = workGradeMap.get(gid);
            if (wg != null) empActiveGradeMap.put(emp, wg);
        });

        // Expected machine count per work grade
        Map<Integer, Integer> workGradeCapacityCountMap = new HashMap<>();
        for (MasterWorkGrade wg : workGradeMap.values()) {
            int count = 0;
            if (wg.getWorkCapacities() != null) {
                count = wg.getWorkCapacities().stream()
                        .mapToInt(cap -> cap.getMachineCount() != null ? cap.getMachineCount() : 0)
                        .sum();
            }
            workGradeCapacityCountMap.put(wg.getWorkGradeId(), count);
        }

        // 4. Data structures for grouping
        Map<Integer, DivisionWorkAnalyticsResponse.DivisionSummaryItem> divSummaryMap = new LinkedHashMap<>();
        for (MasterCommonLookup d : activeDivisions) {
            divSummaryMap.put(d.getLookupId(), DivisionWorkAnalyticsResponse.DivisionSummaryItem.builder()
                    .divisionId(d.getLookupId())
                    .divisionName(d.getLookupValue())
                    .totalAssigned(0)
                    .badCount(0)
                    .goodCount(0)
                    .betterCount(0)
                    .lowCount(0)
                    .equalCount(0)
                    .highCount(0)
                    .build());
        }

        Map<String, DivisionWorkAnalyticsResponse.DepartmentAnalyticsItem> deptAnalyticsMap = new LinkedHashMap<>();

        // Fetch active departments
        List<MasterCommonLookup> activeDepts = lookupRepository.findByCategoryCodeAndIsActive("DEPT", true);
        Map<Integer, String> deptIdToName = new HashMap<>();
        for (MasterCommonLookup dept : activeDepts) {
            deptIdToName.put(dept.getLookupId(), dept.getLookupValue());
        }

        // Pre-populate departments for all active divisions from MasterWorkGrade
        List<MasterWorkGrade> activeGrades = masterWorkGradeRepository.findActiveWithDivisionAndDepartment();
        for (MasterWorkGrade g : activeGrades) {
            if (g.getDivisionId() != null && g.getDepartmentId() != null) {
                Integer divFk = g.getDivisionId().intValue();
                Integer deptFk = g.getDepartmentId().intValue();
                if (divisionId == null || divFk.equals(divisionId)) {
                    String divName = (g.getDivision() != null) ? g.getDivision().getLookupValue() : null;
                    if (divName == null) {
                        for (MasterCommonLookup d : activeDivisions) {
                            if (d.getLookupId().equals(divFk)) { divName = d.getLookupValue(); break; }
                        }
                    }
                    String deptName = (g.getDepartment() != null) ? g.getDepartment().getLookupValue() : deptIdToName.getOrDefault(deptFk, "Dept " + deptFk);
                    String key = divFk + "_" + deptFk;
                    if (!deptAnalyticsMap.containsKey(key)) {
                        deptAnalyticsMap.put(key, DivisionWorkAnalyticsResponse.DepartmentAnalyticsItem.builder()
                                .departmentId(deptFk)
                                .departmentName(deptName)
                                .divisionId(divFk)
                                .divisionName(divName)
                                .badCount(0)
                                .goodCount(0)
                                .betterCount(0)
                                .totalPerformanceLogged(0)
                                .lowCount(0)
                                .equalCount(0)
                                .highCount(0)
                                .totalGradeAnalyzed(0)
                                .build());
                    }
                }
            }
        }

        // Filter assignments and aggregate
        for (EmpMachineAssignment assignment : assignments) {
            EmpJobDetail jd = (assignment.getEmployee() != null) ? assignment.getEmployee().getJobDetail() : null;

            // Filter by salary category if specified (default: Worker)
            if (salaryCategory != null && !salaryCategory.trim().isEmpty() && !"ALL".equalsIgnoreCase(salaryCategory.trim())) {
                String empCatName = (jd != null && jd.getSalaryCategory() != null) ? jd.getSalaryCategory().getCategoryName() : null;
                if (empCatName == null || !empCatName.equalsIgnoreCase(salaryCategory.trim())) {
                    continue;
                }
            }

            // Determine division
            Integer currentDivId = null;
            String currentDivName = null;
            if (jd != null && jd.getDivision() != null) {
                currentDivId = jd.getDivision().getLookupId();
                currentDivName = jd.getDivision().getLookupValue();
            } else if (assignment.getWorkGradeId() != null && workGradeMap.get(assignment.getWorkGradeId()) != null
                    && workGradeMap.get(assignment.getWorkGradeId()).getDivision() != null) {
                currentDivId = workGradeMap.get(assignment.getWorkGradeId()).getDivision().getLookupId();
                currentDivName = workGradeMap.get(assignment.getWorkGradeId()).getDivision().getLookupValue();
            }

            // Determine department
            Integer currentDeptId = null;
            String currentDeptName = "General";
            if (jd != null && jd.getDepartment() != null) {
                currentDeptId = jd.getDepartment().getLookupId();
                currentDeptName = jd.getDepartment().getLookupValue();
            } else if (assignment.getWorkGradeId() != null && workGradeMap.get(assignment.getWorkGradeId()) != null
                    && workGradeMap.get(assignment.getWorkGradeId()).getDepartment() != null) {
                currentDeptId = workGradeMap.get(assignment.getWorkGradeId()).getDepartment().getLookupId();
                currentDeptName = workGradeMap.get(assignment.getWorkGradeId()).getDepartment().getLookupValue();
            }

            // Requirement 3: Performance (Bad, Good, Better)
            String perf = assignment.getPerformance();
            boolean isBad = perf != null && perf.trim().equalsIgnoreCase("Bad");
            boolean isGood = perf != null && perf.trim().equalsIgnoreCase("Good");
            boolean isBetter = perf != null && perf.trim().equalsIgnoreCase("Better");
            boolean hasPerformance = isBad || isGood || isBetter;

            // Requirement 4 & 5: Employee Grade Analysis (Low, Equal, High)
            int actual = (assignment.getMachineIds() != null) ? assignment.getMachineIds().size() : 0;

            Integer wgId = assignment.getWorkGradeId();
            MasterWorkGrade wg = (wgId != null && workGradeMap.containsKey(wgId)) ? workGradeMap.get(wgId) : null;
            if (wg == null) {
                wg = empActiveGradeMap.get(assignment.getEmpNo());
            }

            int expected = 0;
            if (wg != null && workGradeCapacityCountMap.containsKey(wg.getWorkGradeId())) {
                expected = workGradeCapacityCountMap.get(wg.getWorkGradeId());
            }

            boolean isLow = actual < expected;
            boolean isHigh = actual > expected;
            boolean isEqual = actual == expected;

            // Update division summary
            if (currentDivId != null && divSummaryMap.containsKey(currentDivId)) {
                DivisionWorkAnalyticsResponse.DivisionSummaryItem divItem = divSummaryMap.get(currentDivId);
                divItem.setTotalAssigned(divItem.getTotalAssigned() + 1);
                if (isBad) divItem.setBadCount(divItem.getBadCount() + 1);
                if (isGood) divItem.setGoodCount(divItem.getGoodCount() + 1);
                if (isBetter) divItem.setBetterCount(divItem.getBetterCount() + 1);
                if (isLow) divItem.setLowCount(divItem.getLowCount() + 1);
                if (isEqual) divItem.setEqualCount(divItem.getEqualCount() + 1);
                if (isHigh) divItem.setHighCount(divItem.getHighCount() + 1);
            }

            // Update department analytics (if division matches or all divisions)
            if (divisionId == null || (currentDivId != null && currentDivId.equals(divisionId))) {
                String deptKey = (currentDivId != null ? currentDivId : 0) + "_" + ((currentDeptId != null) ? String.valueOf(currentDeptId) : currentDeptName);
                DivisionWorkAnalyticsResponse.DepartmentAnalyticsItem deptItem = deptAnalyticsMap.get(deptKey);
                if (deptItem == null) {
                    deptItem = DivisionWorkAnalyticsResponse.DepartmentAnalyticsItem.builder()
                            .departmentId(currentDeptId)
                            .departmentName(currentDeptName)
                            .divisionId(currentDivId)
                            .divisionName(currentDivName)
                            .badCount(0)
                            .goodCount(0)
                            .betterCount(0)
                            .totalPerformanceLogged(0)
                            .lowCount(0)
                            .equalCount(0)
                            .highCount(0)
                            .totalGradeAnalyzed(0)
                            .build();
                    deptAnalyticsMap.put(deptKey, deptItem);
                }

                if (isBad) deptItem.setBadCount(deptItem.getBadCount() + 1);
                if (isGood) deptItem.setGoodCount(deptItem.getGoodCount() + 1);
                if (isBetter) deptItem.setBetterCount(deptItem.getBetterCount() + 1);
                if (hasPerformance) deptItem.setTotalPerformanceLogged(deptItem.getTotalPerformanceLogged() + 1);

                if (isLow) deptItem.setLowCount(deptItem.getLowCount() + 1);
                if (isEqual) deptItem.setEqualCount(deptItem.getEqualCount() + 1);
                if (isHigh) deptItem.setHighCount(deptItem.getHighCount() + 1);
                deptItem.setTotalGradeAnalyzed(deptItem.getTotalGradeAnalyzed() + 1);
            }
        }
        // Task work, read the same way as machine work: Bad/Good/Better per rated person and
        // Low/Equal/High per team (size against the persons its tasks need).
        List<com.jeevantech.payroll.service.employee.TaskPerformanceService.MemberOutcome> taskOutcomes =
                taskPerformanceService.memberOutcomes(startDate, endDate);
        if (!taskOutcomes.isEmpty()) {
            // Like machine work, a person counts under their own division and department (the
            // team's are only the fallback), and the salary category filter applies to the person.
            boolean categoryFiltered = salaryCategory != null && !salaryCategory.trim().isEmpty()
                    && !"ALL".equalsIgnoreCase(salaryCategory.trim());
            Map<String, EmpJobDetail> memberJob = new HashMap<>();
            List<String> memberNos = taskOutcomes.stream().map(o -> o.empNo()).distinct().collect(Collectors.toList());
            for (com.jeevantech.payroll.entity.employee.EmpMaster e : empMasterRepository.findAllByEmpNoInWithJobDetail(memberNos)) {
                if (e.getJobDetail() != null) memberJob.put(e.getEmpNo(), e.getJobDetail());
            }
            Set<Long> teamsCounted = new HashSet<>();
            for (var o : taskOutcomes) {
                EmpJobDetail jd = memberJob.get(o.empNo());
                if (categoryFiltered) {
                    String cat = (jd != null && jd.getSalaryCategory() != null) ? jd.getSalaryCategory().getCategoryName() : null;
                    if (cat == null || !cat.equalsIgnoreCase(salaryCategory.trim())) continue;
                }
                Integer divId = (jd != null && jd.getDivision() != null) ? jd.getDivision().getLookupId()
                        : (o.divisionId() != null ? o.divisionId().intValue() : null);
                Integer deptId = (jd != null && jd.getDepartment() != null) ? jd.getDepartment().getLookupId()
                        : (o.departmentId() != null ? o.departmentId().intValue() : null);
                boolean firstOfTeam = teamsCounted.add(o.assignmentId());
                boolean bad = "Bad".equals(o.band()), good = "Good".equals(o.band()), better = "Better".equals(o.band());
                boolean low = "Low".equals(o.headcountBand()), equal = "Equal".equals(o.headcountBand()), high = "High".equals(o.headcountBand());

                if (divId != null && divSummaryMap.containsKey(divId)) {
                    var item = divSummaryMap.get(divId);
                    item.setTaskTotalAssigned(item.getTaskTotalAssigned() + 1);
                    if (bad) item.setTaskBadCount(item.getTaskBadCount() + 1);
                    if (good) item.setTaskGoodCount(item.getTaskGoodCount() + 1);
                    if (better) item.setTaskBetterCount(item.getTaskBetterCount() + 1);
                    if (firstOfTeam) {
                        if (low) item.setTaskLowCount(item.getTaskLowCount() + 1);
                        if (equal) item.setTaskEqualCount(item.getTaskEqualCount() + 1);
                        if (high) item.setTaskHighCount(item.getTaskHighCount() + 1);
                    }
                }
                if (divisionId == null || (divId != null && divId.equals(divisionId))) {
                    String deptKey = (divId != null ? divId : 0) + "_" + (deptId != null ? String.valueOf(deptId) : "General");
                    var deptItem = deptAnalyticsMap.get(deptKey);
                    if (deptItem == null) {
                        deptItem = DivisionWorkAnalyticsResponse.DepartmentAnalyticsItem.builder()
                                .departmentId(deptId)
                                .departmentName(deptId != null ? deptIdToName.getOrDefault(deptId, "Dept " + deptId) : "General")
                                .divisionId(divId)
                                .divisionName(divId != null && divSummaryMap.containsKey(divId) ? divSummaryMap.get(divId).getDivisionName() : null)
                                .build();
                        deptAnalyticsMap.put(deptKey, deptItem);
                    }
                    if (bad) deptItem.setTaskBadCount(deptItem.getTaskBadCount() + 1);
                    if (good) deptItem.setTaskGoodCount(deptItem.getTaskGoodCount() + 1);
                    if (better) deptItem.setTaskBetterCount(deptItem.getTaskBetterCount() + 1);
                    if (bad || good || better) deptItem.setTaskTotalPerformanceLogged(deptItem.getTaskTotalPerformanceLogged() + 1);
                    if (firstOfTeam) {
                        if (low) deptItem.setTaskLowCount(deptItem.getTaskLowCount() + 1);
                        if (equal) deptItem.setTaskEqualCount(deptItem.getTaskEqualCount() + 1);
                        if (high) deptItem.setTaskHighCount(deptItem.getTaskHighCount() + 1);
                        deptItem.setTaskTeamsAnalyzed(deptItem.getTaskTeamsAnalyzed() + 1);
                    }
                }
            }
        }

        return DivisionWorkAnalyticsResponse.builder()
                .totalDivisions(totalDivisions)
                .divisions(divisionInfos)
                .period(normalizedPeriod)
                .startDate(startDate)
                .endDate(endDate)
                .selectedDivisionId(divisionId)
                .selectedDivisionName(selectedDivisionName)
                .salaryCategory(salaryCategory)
                .divisionSummaries(new ArrayList<>(divSummaryMap.values()))
                .departmentAnalytics(new ArrayList<>(deptAnalyticsMap.values()))
                .build();
    }


    public ShiftManpowerAnalyticsResponse getShiftManpowerAnalytics(
            LocalDate targetDate, Integer branchId, Integer divisionId, Integer departmentId) {

        // 1. Target Date defaults to Previous Day if not provided
        LocalDate date = (targetDate != null) ? targetDate : LocalDate.now().minusDays(1);
        String formattedDate = date.format(DateTimeFormatter.ofPattern("dd MMM yyyy"));

        // 2. Load metadata options
        List<MasterBranch> allBranches = branchRepository.findAll();
        List<ShiftManpowerAnalyticsResponse.FilterOption> branchOptions = allBranches.stream()
                .map(b -> new ShiftManpowerAnalyticsResponse.FilterOption(b.getBranchId(), b.getBranchName()))
                .sorted(Comparator.comparing(ShiftManpowerAnalyticsResponse.FilterOption::getName))
                .collect(Collectors.toList());

        List<MasterCommonLookup> activeDivisions = lookupRepository.findByCategoryCodeAndIsActive("DIV", true);
        List<ShiftManpowerAnalyticsResponse.FilterOption> divisionOptions = activeDivisions.stream()
                .map(d -> new ShiftManpowerAnalyticsResponse.FilterOption(d.getLookupId(), d.getLookupValue()))
                .sorted(Comparator.comparing(ShiftManpowerAnalyticsResponse.FilterOption::getName))
                .collect(Collectors.toList());

        List<MasterCommonLookup> activeDepartments = lookupRepository.findByCategoryCodeAndIsActive("DEPT", true);

        Map<Integer, Set<Integer>> divToDeptIdsMap = new HashMap<>();
        List<RequiredManPower> allRequiredEntries = requiredManPowerRepository.findAllActiveWithDetails();
        for (RequiredManPower r : allRequiredEntries) {
            if (r.getDivision() != null && r.getDepartment() != null) {
                divToDeptIdsMap.computeIfAbsent(r.getDivision().getLookupId(), k -> new HashSet<>())
                        .add(r.getDepartment().getLookupId());
            }
        }
        List<MasterWorkGrade> activeGrades = masterWorkGradeRepository.findActiveWithDivisionAndDepartment();
        for (MasterWorkGrade g : activeGrades) {
            if (g.getDivisionId() != null && g.getDepartmentId() != null) {
                divToDeptIdsMap.computeIfAbsent(g.getDivisionId().intValue(), k -> new HashSet<>())
                        .add(g.getDepartmentId().intValue());
            }
        }

        List<ShiftManpowerAnalyticsResponse.DepartmentFilterOption> deptOptions = new ArrayList<>();
        for (MasterCommonLookup dept : activeDepartments) {
            boolean mapped = false;
            for (Map.Entry<Integer, Set<Integer>> entry : divToDeptIdsMap.entrySet()) {
                if (entry.getValue().contains(dept.getLookupId())) {
                    deptOptions.add(new ShiftManpowerAnalyticsResponse.DepartmentFilterOption(
                            dept.getLookupId(), dept.getLookupValue(), entry.getKey()));
                    mapped = true;
                }
            }
            if (!mapped) {
                deptOptions.add(new ShiftManpowerAnalyticsResponse.DepartmentFilterOption(
                        dept.getLookupId(), dept.getLookupValue(), null));
            }
        }
        deptOptions.sort(Comparator.comparing(ShiftManpowerAnalyticsResponse.DepartmentFilterOption::getName));

        // 3. Resolve selections
        Integer effectiveBranchId = branchId;
        Integer effectiveDivisionId = divisionId;

        String selectedBranchName = null;
        if (effectiveBranchId != null) {
            for (ShiftManpowerAnalyticsResponse.FilterOption b : branchOptions) {
                if (b.getId().equals(effectiveBranchId)) {
                    selectedBranchName = b.getName();
                    break;
                }
            }
        }

        String selectedDivisionName = null;
        if (effectiveDivisionId != null) {
            for (ShiftManpowerAnalyticsResponse.FilterOption d : divisionOptions) {
                if (d.getId().equals(effectiveDivisionId)) {
                    selectedDivisionName = d.getName();
                    break;
                }
            }
        }

        String selectedDepartmentName = null;
        if (departmentId != null) {
            for (ShiftManpowerAnalyticsResponse.DepartmentFilterOption d : deptOptions) {
                if (d.getId().equals(departmentId)) {
                    selectedDepartmentName = d.getName();
                    break;
                }
            }
        }

        // 4. Load all active shifts
        List<MasterShift> activeShifts = shiftRepository.findByIsActiveTrue();
        activeShifts.sort(Comparator.comparing(MasterShift::getShiftId));

        // 5. Query attendance from emp_attend_daily_summary for target date
        List<EmpAttendDailySummary> summaries = attendDailySummaryRepository.findAllByDateRangeLight(date, date);

        // Only APPROVED overtime counts towards manpower; pending/rejected requests are ignored.
        Map<String, Integer> approvedOtMinsByEmp = new HashMap<>();
        for (Object[] row : empOvertimeRepository.sumApprovedOvertimeMinutesByDate(date)) {
            approvedOtMinsByEmp.put((String) row[0], ((Number) row[1]).intValue());
        }

        Set<String> pendingEmpNos = new HashSet<>(empOvertimeRepository.findPendingEmpNosByDate(date));
        Set<String> waitingEmpNos = new HashSet<>();

        // 6. Gather candidate departments to process
        List<ShiftManpowerAnalyticsResponse.DepartmentFilterOption> candidateDepts = new ArrayList<>();
        Set<Integer> seenDeptIds = new HashSet<>();
        for (ShiftManpowerAnalyticsResponse.DepartmentFilterOption d : deptOptions) {
            if (departmentId != null && !d.getId().equals(departmentId)) {
                continue;
            }
            if (departmentId == null && effectiveDivisionId != null && d.getDivisionId() != null && !d.getDivisionId().equals(effectiveDivisionId)) {
                continue;
            }
            if (seenDeptIds.add(d.getId())) {
                candidateDepts.add(d);
            }
        }

        // 7. Process department by department
        List<ShiftManpowerAnalyticsResponse.DepartmentManpowerGroup> departmentGroups = new ArrayList<>();
        List<ShiftManpowerAnalyticsResponse.ShiftManpowerItem> allShifts = new ArrayList<>();

        double grandSumRequired = 0.0;
        double grandSumPresent = 0.0;
        int grandSumPresentCount = 0;
        double grandSumPresentHours = 0.0;
        double grandSumOt = 0.0;
        int grandSumOtCount = 0;
        double grandSumOtHours = 0.0;
        double grandSumTotal = 0.0;
        double grandSumExtra = 0.0;
        double grandSumHalfDayExtra = 0.0;
        double grandSumWeekOffExtra = 0.0;

        class ShiftAcc {
            double workHours = 0.0;
            double presentHeads = 0.0;
            int presentCount = 0;
            int otMinutes = 0;
            int halfDayOtMinutes = 0;
            int weekOffOtMinutes = 0;
            int otCount = 0;
        }

        for (ShiftManpowerAnalyticsResponse.DepartmentFilterOption targetDept : candidateDepts) {
            Integer deptId = targetDept.getId();
            String deptName = targetDept.getName();

            // Query required manpower for this department
            Map<Integer, Double> deptShiftRequired = new HashMap<>();
            for (RequiredManPower r : allRequiredEntries) {
                Integer rDiv = (r.getDivision() != null) ? r.getDivision().getLookupId() : null;
                Integer rDept = (r.getDepartment() != null) ? r.getDepartment().getLookupId() : null;
                Integer rShift = (r.getShift() != null) ? r.getShift().getShiftId() : null;

                if (rShift != null && deptId.equals(rDept)) {
                    if (effectiveDivisionId == null || effectiveDivisionId.equals(rDiv)) {
                        double needed = (r.getManPowerNeeded() != null) ? r.getManPowerNeeded().doubleValue() : 0.0;
                        deptShiftRequired.merge(rShift, needed, Double::sum);
                    }
                }
            }

            // Query attendance for this department
            Map<Integer, ShiftAcc> deptShiftAccMap = new HashMap<>();
            for (EmpAttendDailySummary s : summaries) {
                if (effectiveBranchId != null) {
                    Integer sBranchId = (s.getBranch() != null) ? s.getBranch().getBranchId() : null;
                    if (sBranchId == null || !sBranchId.equals(effectiveBranchId)) {
                        continue;
                    }
                }

                EmpJobDetail jd = (s.getEmployee() != null) ? s.getEmployee().getJobDetail() : null;
                Integer sDivId = (jd != null && jd.getDivision() != null) ? jd.getDivision().getLookupId() : null;
                Integer sDeptId = (jd != null && jd.getDepartment() != null) ? jd.getDepartment().getLookupId() : null;

                if (sDeptId == null || !sDeptId.equals(deptId)) {
                    continue;
                }
                if (effectiveDivisionId != null && (sDivId == null || !sDivId.equals(effectiveDivisionId))) {
                    continue;
                }

                Integer sShiftId = (s.getShift() != null) ? s.getShift().getShiftId() : null;
                if (sShiftId == null) {
                    continue;
                }

                ShiftAcc acc = deptShiftAccMap.computeIfAbsent(sShiftId, k -> new ShiftAcc());

                String status = s.getStatus();
                boolean isPresent = "PRESENT".equalsIgnoreCase(status);
                boolean isHalfDay = "HALF_DAY".equalsIgnoreCase(status);
                boolean isWeekOff = "WEEK_OFF".equalsIgnoreCase(status);
                BigDecimal workHrs = s.getTotalWorkHours();

                String empNo = (s.getEmployee() != null) ? s.getEmployee().getEmpNo() : null;
                Integer otM = empNo != null ? approvedOtMinsByEmp.get(empNo) : null;
                boolean hasExtra = otM != null && otM > 0;
                if (empNo != null && (pendingEmpNos.contains(empNo)
                        || (isWeekOff && !hasExtra && workHrs != null && workHrs.doubleValue() > 0))) {
                    waitingEmpNos.add(empNo);
                }

                // Present manpower is a head count: one per person present, half for a half day.
                // Work on a week off is not presence: it counts only as approved extra.
                if (isWeekOff) {
                    // counted below, once approved
                } else if (workHrs != null && workHrs.doubleValue() > 0) {
                    acc.workHours += workHrs.doubleValue();
                    acc.presentHeads += isHalfDay ? 0.5 : 1.0;
                    acc.presentCount++;
                } else if (isPresent) {
                    acc.presentHeads += 1.0;
                    acc.presentCount++;
                } else if (isHalfDay) {
                    acc.presentHeads += 0.5;
                    acc.presentCount++;
                }

                if (hasExtra) {
                    if (isWeekOff) {
                        acc.weekOffOtMinutes += otM;
                    } else if (status != null && status.toUpperCase().startsWith("HALF_DAY")) {
                        acc.halfDayOtMinutes += otM;
                    } else {
                        acc.otMinutes += otM;
                    }
                    acc.otCount++;
                }
            }

            // Build shift rows for this department
            List<ShiftManpowerAnalyticsResponse.ShiftManpowerItem> deptShiftRows = new ArrayList<>();
            double deptSumRequired = 0.0;
            double deptSumPresent = 0.0;
            int deptSumPresentCount = 0;
            double deptSumPresentHours = 0.0;
            double deptSumOt = 0.0;
            int deptSumOtCount = 0;
            double deptSumOtHours = 0.0;
            double deptSumTotal = 0.0;
            double deptSumExtra = 0.0;
            double deptSumHalfDayExtra = 0.0;
            double deptSumWeekOffExtra = 0.0;

            for (MasterShift shift : activeShifts) {
                Integer sId = shift.getShiftId();
                double required = deptShiftRequired.getOrDefault(sId, 0.0);

                ShiftAcc acc = deptShiftAccMap.get(sId);
                double pWorkHours = (acc != null) ? acc.workHours : 0.0;
                int pCount = (acc != null) ? acc.presentCount : 0;
                double presentEmpDays = (acc != null) ? Math.round(acc.presentHeads * 10.0) / 10.0 : 0.0;

                int normalMins = (acc != null) ? acc.otMinutes : 0;
                int halfDayMins = (acc != null) ? acc.halfDayOtMinutes : 0;
                int weekOffMins = (acc != null) ? acc.weekOffOtMinutes : 0;
                int otMins = normalMins + halfDayMins + weekOffMins;
                int otCount = (acc != null) ? acc.otCount : 0;
                double otHours = Math.round((otMins / 60.0) * 10.0) / 10.0;
                // Extra manpower = approved hours / the shift's own working hours.
                int shiftMins = shiftWorkingMins(shift);
                double extraEmpDays = shiftMins > 0 ? Math.round((normalMins / (double) shiftMins) * 10.0) / 10.0 : 0.0;
                double halfDayEmpDays = shiftMins > 0 ? Math.round((halfDayMins / (double) shiftMins) * 10.0) / 10.0 : 0.0;
                double weekOffEmpDays = shiftMins > 0 ? Math.round((weekOffMins / (double) shiftMins) * 10.0) / 10.0 : 0.0;
                double otEmpDays = Math.round((extraEmpDays + halfDayEmpDays + weekOffEmpDays) * 10.0) / 10.0;

                double totalActual = Math.round((presentEmpDays + otEmpDays) * 10.0) / 10.0;
                double diff = Math.round((totalActual - required) * 10.0) / 10.0;

                // "Also, only display the values that are available in the table"
                boolean hasValue = (required > 0.05) || (presentEmpDays > 0.05) || (otEmpDays > 0.05) || (totalActual > 0.05) || (pCount > 0) || (otCount > 0);
                if (!hasValue) {
                    continue;
                }

                String status;
                String statusLabel;
                if (diff < -0.05) {
                    status = "SHORTAGE";
                    statusLabel = diff + " (Shortage)";
                } else if (diff > 0.05) {
                    status = "EXCESS";
                    statusLabel = "+" + diff + " (Excess)";
                } else {
                    status = "BALANCED";
                    statusLabel = "0 (Met)";
                }

                String timing = "";
                if (shift.getStartTime() != null && shift.getEndTime() != null) {
                    timing = shift.getStartTime().toString().substring(0, 5) + " - " + shift.getEndTime().toString().substring(0, 5);
                }

                deptShiftRows.add(ShiftManpowerAnalyticsResponse.ShiftManpowerItem.builder()
                        .shiftId(sId)
                        .shiftCode(shift.getShiftCode())
                        .shiftName(shift.getShiftName())
                        .timing(timing)
                        .departmentId(deptId)
                        .departmentName(deptName)
                        .required(required)
                        .present(presentEmpDays)
                        .presentCount(pCount)
                        .presentHours(pWorkHours)
                        .extra(extraEmpDays)
                        .halfDayExtra(halfDayEmpDays)
                        .weekOffExtra(weekOffEmpDays)
                        .ot(otEmpDays)
                        .otCount(otCount)
                        .otHours(otHours)
                        .total(totalActual)
                        .difference(diff)
                        .status(status)
                        .statusLabel(statusLabel)
                        .build());

                deptSumRequired += required;
                deptSumPresent += presentEmpDays;
                deptSumPresentCount += pCount;
                deptSumPresentHours += pWorkHours;
                deptSumOt += otEmpDays;
                deptSumOtCount += otCount;
                deptSumOtHours += otHours;
                deptSumTotal += totalActual;
                deptSumExtra += extraEmpDays;
                deptSumHalfDayExtra += halfDayEmpDays;
                deptSumWeekOffExtra += weekOffEmpDays;
            }

            // If department has active shifts with values, add to departmentGroups
            if (!deptShiftRows.isEmpty()) {
                deptSumRequired = Math.round(deptSumRequired * 10.0) / 10.0;
                deptSumPresent = Math.round(deptSumPresent * 10.0) / 10.0;
                deptSumPresentHours = Math.round(deptSumPresentHours * 10.0) / 10.0;
                deptSumOt = Math.round(deptSumOt * 10.0) / 10.0;
                deptSumOtHours = Math.round(deptSumOtHours * 10.0) / 10.0;
                deptSumTotal = Math.round(deptSumTotal * 10.0) / 10.0;
                double deptSumDiff = Math.round((deptSumTotal - deptSumRequired) * 10.0) / 10.0;

                String deptStatus;
                String deptStatusLabel;
                if (deptSumDiff < -0.05) {
                    deptStatus = "SHORTAGE";
                    deptStatusLabel = deptSumDiff + " (Shortage)";
                } else if (deptSumDiff > 0.05) {
                    deptStatus = "EXCESS";
                    deptStatusLabel = "+" + deptSumDiff + " (Excess)";
                } else {
                    deptStatus = "BALANCED";
                    deptStatusLabel = "0 (Met)";
                }

                ShiftManpowerAnalyticsResponse.ShiftManpowerItem deptTotalRow = ShiftManpowerAnalyticsResponse.ShiftManpowerItem.builder()
                        .shiftName("Total (" + deptName + ")")
                        .departmentId(deptId)
                        .departmentName(deptName)
                        .required(deptSumRequired)
                        .present(deptSumPresent)
                        .presentCount(deptSumPresentCount)
                        .presentHours(deptSumPresentHours)
                        .extra(Math.round(deptSumExtra * 10.0) / 10.0)
                        .halfDayExtra(Math.round(deptSumHalfDayExtra * 10.0) / 10.0)
                        .weekOffExtra(Math.round(deptSumWeekOffExtra * 10.0) / 10.0)
                        .ot(deptSumOt)
                        .otCount(deptSumOtCount)
                        .otHours(deptSumOtHours)
                        .total(deptSumTotal)
                        .difference(deptSumDiff)
                        .status(deptStatus)
                        .statusLabel(deptStatusLabel)
                        .build();

                String deptDivName = null;
                if (targetDept.getDivisionId() != null) {
                    for (ShiftManpowerAnalyticsResponse.FilterOption div : divisionOptions) {
                        if (div.getId().equals(targetDept.getDivisionId())) {
                            deptDivName = div.getName();
                            break;
                        }
                    }
                }

                departmentGroups.add(ShiftManpowerAnalyticsResponse.DepartmentManpowerGroup.builder()
                        .departmentId(deptId)
                        .departmentName(deptName)
                        .divisionId(targetDept.getDivisionId())
                        .divisionName(deptDivName)
                        .shifts(deptShiftRows)
                        .total(deptTotalRow)
                        .build());

                allShifts.addAll(deptShiftRows);

                grandSumRequired += deptSumRequired;
                grandSumPresent += deptSumPresent;
                grandSumPresentCount += deptSumPresentCount;
                grandSumPresentHours += deptSumPresentHours;
                grandSumOt += deptSumOt;
                grandSumOtCount += deptSumOtCount;
                grandSumOtHours += deptSumOtHours;
                grandSumTotal += deptSumTotal;
                grandSumExtra += deptSumExtra;
                grandSumHalfDayExtra += deptSumHalfDayExtra;
                grandSumWeekOffExtra += deptSumWeekOffExtra;
            }
        }

        // 8. Assemble Grand Total Row
        grandSumRequired = Math.round(grandSumRequired * 10.0) / 10.0;
        grandSumPresent = Math.round(grandSumPresent * 10.0) / 10.0;
        grandSumPresentHours = Math.round(grandSumPresentHours * 10.0) / 10.0;
        grandSumOt = Math.round(grandSumOt * 10.0) / 10.0;
        grandSumOtHours = Math.round(grandSumOtHours * 10.0) / 10.0;
        grandSumTotal = Math.round(grandSumTotal * 10.0) / 10.0;
        double grandSumDiff = Math.round((grandSumTotal - grandSumRequired) * 10.0) / 10.0;

        String grandStatus;
        String grandStatusLabel;
        if (grandSumDiff < -0.05) {
            grandStatus = "SHORTAGE";
            grandStatusLabel = grandSumDiff + " (Shortage)";
        } else if (grandSumDiff > 0.05) {
            grandStatus = "EXCESS";
            grandStatusLabel = "+" + grandSumDiff + " (Excess)";
        } else {
            grandStatus = "BALANCED";
            grandStatusLabel = "0 (Met)";
        }

        ShiftManpowerAnalyticsResponse.ShiftManpowerItem grandTotalRow = ShiftManpowerAnalyticsResponse.ShiftManpowerItem.builder()
                .shiftName("Total")
                .required(grandSumRequired)
                .present(grandSumPresent)
                .presentCount(grandSumPresentCount)
                .presentHours(grandSumPresentHours)
                .extra(Math.round(grandSumExtra * 10.0) / 10.0)
                .halfDayExtra(Math.round(grandSumHalfDayExtra * 10.0) / 10.0)
                .weekOffExtra(Math.round(grandSumWeekOffExtra * 10.0) / 10.0)
                .ot(grandSumOt)
                .otCount(grandSumOtCount)
                .otHours(grandSumOtHours)
                .total(grandSumTotal)
                .difference(grandSumDiff)
                .status(grandStatus)
                .statusLabel(grandStatusLabel)
                .build();

        return ShiftManpowerAnalyticsResponse.builder()
                .date(date)
                .formattedDate(formattedDate)
                .branches(branchOptions)
                .divisions(divisionOptions)
                .departments(deptOptions)
                .selectedBranchId(effectiveBranchId)
                .selectedBranchName(selectedBranchName)
                .selectedDivisionId(effectiveDivisionId)
                .selectedDivisionName(selectedDivisionName)
                .selectedDepartmentId(departmentId)
                .selectedDepartmentName(selectedDepartmentName)
                .shifts(allShifts)
                .departmentGroups(departmentGroups)
                .total(grandTotalRow)
                .waitingForApproval(waitingEmpNos.size())
                .build();
    }

    /** A shift's own working hours in minutes: the configured duration, else end minus start less breaks. */
    private static int shiftWorkingMins(MasterShift shift) {
        if (shift.getWorkDurationMins() != null && shift.getWorkDurationMins() > 0) return shift.getWorkDurationMins();
        if (shift.getStartTime() == null || shift.getEndTime() == null) return 0;
        int mins = (int) java.time.Duration.between(shift.getStartTime(), shift.getEndTime()).toMinutes();
        if (mins <= 0) mins += 24 * 60;
        return mins - (shift.getBreakDurationMins() != null ? shift.getBreakDurationMins() : 0);
    }


    public RecruitmentAlertResponse getRecruitmentAlertAnalytics(
            LocalDate targetDate, Integer branchId, Integer divisionId) {

        // 1. Target Date defaults to Previous Day
        LocalDate date = (targetDate != null) ? targetDate : LocalDate.now().minusDays(1);
        String formattedDate = date.format(DateTimeFormatter.ofPattern("dd MMM yyyy"));

        // 2. Metadata options
        List<MasterBranch> allBranches = branchRepository.findAll();
        List<RecruitmentAlertResponse.FilterOption> branchOptions = allBranches.stream()
                .map(b -> new RecruitmentAlertResponse.FilterOption(b.getBranchId(), b.getBranchName()))
                .sorted(Comparator.comparing(RecruitmentAlertResponse.FilterOption::getName))
                .collect(Collectors.toList());

        List<MasterCommonLookup> activeDivisions = lookupRepository.findByCategoryCodeAndIsActive("DIV", true);
        List<RecruitmentAlertResponse.FilterOption> divisionOptions = activeDivisions.stream()
                .map(d -> new RecruitmentAlertResponse.FilterOption(d.getLookupId(), d.getLookupValue()))
                .sorted(Comparator.comparing(RecruitmentAlertResponse.FilterOption::getName))
                .collect(Collectors.toList());

        // 3. Resolve selected division & branch
        Integer effectiveDivisionId = divisionId;
        if (effectiveDivisionId == null && !divisionOptions.isEmpty()) {
            effectiveDivisionId = divisionOptions.get(0).getId();
        }

        String selectedBranchName = null;
        if (branchId != null) {
            for (RecruitmentAlertResponse.FilterOption b : branchOptions) {
                if (b.getId().equals(branchId)) {
                    selectedBranchName = b.getName();
                    break;
                }
            }
        }

        String selectedDivisionName = null;
        if (effectiveDivisionId != null) {
            for (RecruitmentAlertResponse.FilterOption d : divisionOptions) {
                if (d.getId().equals(effectiveDivisionId)) {
                    selectedDivisionName = d.getName();
                    break;
                }
            }
        }

        // 4. Find all departments for this division
        // From RequiredManPower, MasterWorkGrade, and all active departments
        List<RequiredManPower> allRequiredEntries = requiredManPowerRepository.findAllActiveWithDetails();
        Map<Integer, String> deptIdToNameMap = new LinkedHashMap<>();
        Map<Integer, Double> deptRequiredMap = new HashMap<>();

        for (RequiredManPower r : allRequiredEntries) {
            Integer rDiv = (r.getDivision() != null) ? r.getDivision().getLookupId() : null;
            if (effectiveDivisionId == null || effectiveDivisionId.equals(rDiv)) {
                if (r.getDepartment() != null) {
                    Integer deptId = r.getDepartment().getLookupId();
                    String deptName = r.getDepartment().getLookupValue();
                    deptIdToNameMap.putIfAbsent(deptId, deptName);
                    // Required = man power needed + week-off man power + absentees (Required Man Power master).
                    double needed = (r.getManPowerNeeded() != null ? r.getManPowerNeeded() : 0)
                            + (r.getWeekoffManPower() != null ? r.getWeekoffManPower() : 0)
                            + (r.getAbsentees() != null ? r.getAbsentees() : 0);
                    deptRequiredMap.put(deptId, deptRequiredMap.getOrDefault(deptId, 0.0) + needed);
                }
            }
        }

        List<MasterWorkGrade> activeGrades = masterWorkGradeRepository.findActiveWithDivisionAndDepartment();
        for (MasterWorkGrade g : activeGrades) {
            if (g.getDivisionId() != null && (effectiveDivisionId == null || g.getDivisionId().intValue() == effectiveDivisionId)) {
                if (g.getDepartmentId() != null) {
                    Integer deptId = g.getDepartmentId().intValue();
                    String deptName = (g.getDepartment() != null) ? g.getDepartment().getLookupValue() : ("Dept " + deptId);
                    deptIdToNameMap.putIfAbsent(deptId, deptName);
                }
            }
        }

        // If no departments mapped yet, include active departments from lookup
        if (deptIdToNameMap.isEmpty()) {
            List<MasterCommonLookup> allDepts = lookupRepository.findByCategoryCodeAndIsActive("DEPT", true);
            for (MasterCommonLookup d : allDepts) {
                deptIdToNameMap.put(d.getLookupId(), d.getLookupValue());
            }
        }

        // 5. Query attendance for target date
        List<EmpAttendDailySummary> summaries = attendDailySummaryRepository.findAllByDateRangeLight(date, date);

        class DeptAcc {
            double presentManpower = 0.0;
            int presentCount = 0;
            double presentHours = 0.0;
            int weekOffCount = 0;
            int leaveCount = 0;
            int otMinutes = 0;
            int otCount = 0;
        }

        Map<Integer, DeptAcc> deptAccMap = new HashMap<>();

        for (EmpAttendDailySummary s : summaries) {
            if (branchId != null) {
                Integer sBranchId = (s.getBranch() != null) ? s.getBranch().getBranchId() : null;
                if (sBranchId == null || !sBranchId.equals(branchId)) {
                    continue;
                }
            }

            EmpJobDetail jd = (s.getEmployee() != null) ? s.getEmployee().getJobDetail() : null;
            Integer sDivId = (jd != null && jd.getDivision() != null) ? jd.getDivision().getLookupId() : null;
            Integer sDeptId = (jd != null && jd.getDepartment() != null) ? jd.getDepartment().getLookupId() : null;

            if (effectiveDivisionId != null && (sDivId == null || !sDivId.equals(effectiveDivisionId))) {
                continue;
            }
            if (sDeptId == null) {
                continue;
            }

            // Register department name if encountered
            if (jd.getDepartment() != null) {
                deptIdToNameMap.putIfAbsent(sDeptId, jd.getDepartment().getLookupValue());
            }

            DeptAcc acc = deptAccMap.computeIfAbsent(sDeptId, k -> new DeptAcc());

            String status = (s.getStatus() != null) ? s.getStatus().trim().toUpperCase() : "ABSENT";
            String actionType = (s.getActionType() != null) ? s.getActionType().trim().toUpperCase() : "";
            BigDecimal workHrs = s.getTotalWorkHours();
            double workHrsVal = (workHrs != null) ? workHrs.doubleValue() : 0.0;

            boolean isPresent = "PRESENT".equals(status);
            boolean isOnDuty = "ON_DUTY".equals(status) || (s.getOnDutyMins() != null && s.getOnDutyMins() > 0);
            boolean isHalfDay = "HALF_DAY".equals(status);
            boolean isWeekOff = "WEEK_OFF".equals(status) || "WORKED_ON_WEEKOFF".equals(actionType);
            boolean isLeave = "LEAVE".equals(status);

            // Present is a head count by status (a half day counts 0.5), never worked hours.
            if (isPresent || isOnDuty) {
                acc.presentManpower += 1.0;
                acc.presentHours += workHrsVal;
                acc.presentCount++;
            } else if (isHalfDay) {
                acc.presentManpower += 0.5;
                acc.presentHours += workHrsVal;
                acc.presentCount++;
            }
            // Week off and leave are counted on their own, independent of Present.
            if (isWeekOff) {
                acc.weekOffCount++;
            }
            if (isLeave) {
                acc.leaveCount++;
            }

        }

        // 6. Build department rows matching table in Image
        // dept. | present | week off | leave | total | required | difference
        List<RecruitmentAlertResponse.DepartmentRecruitmentItem> rows = new ArrayList<>();
        double sumPresent = 0.0;
        int sumPresentCount = 0;
        double sumPresentHours = 0.0;
        int sumWeekOff = 0;
        int sumLeave = 0;
        double sumOt = 0.0;
        double sumOtHours = 0.0;
        int sumOtCount = 0;
        double sumTotal = 0.0;
        double sumRequired = 0.0;

        for (Map.Entry<Integer, String> deptEntry : deptIdToNameMap.entrySet()) {
            Integer deptId = deptEntry.getKey();
            String deptName = deptEntry.getValue();

            DeptAcc acc = deptAccMap.get(deptId);
            double presVal = (acc != null) ? Math.round(acc.presentManpower * 10.0) / 10.0 : 0.0;
            int presCount = (acc != null) ? acc.presentCount : 0;
            double presHrs = (acc != null) ? Math.round(acc.presentHours * 10.0) / 10.0 : 0.0;
            int wOff = (acc != null) ? acc.weekOffCount : 0;
            int lve = (acc != null) ? acc.leaveCount : 0;

            int otMins = (acc != null) ? acc.otMinutes : 0;
            int otCnt = (acc != null) ? acc.otCount : 0;
            double otHrs = Math.round((otMins / 60.0) * 10.0) / 10.0;
            double otVal = 0.0; // overtime is not part of this table

            // Total actual manpower = Present + Week Off + Leave.
            double totActual = Math.round((presVal + wOff + lve) * 10.0) / 10.0;
            double reqVal = Math.round(deptRequiredMap.getOrDefault(deptId, 0.0) * 10.0) / 10.0;
            double diff = Math.round((totActual - reqVal) * 10.0) / 10.0;

            // If a department has a value, display that department in the table. Departments without any values should not be displayed.
            boolean hasValue = (presVal > 0.05) || (wOff > 0) || (lve > 0) || (otVal > 0.05) || (totActual > 0.05) || (reqVal > 0.05) || (presCount > 0);
            if (!hasValue) {
                continue;
            }

            boolean isAlert = diff < -0.05;
            String status;
            String statusLabel;
            if (isAlert) {
                status = "SHORTAGE";
                statusLabel = diff + " Shortage";
            } else if (diff > 0.05) {
                status = "EXCESS";
                statusLabel = "+" + diff + " Excess";
            } else {
                status = "MET";
                statusLabel = "0 Met";
            }

            rows.add(RecruitmentAlertResponse.DepartmentRecruitmentItem.builder()
                    .departmentId(deptId)
                    .departmentName(deptName)
                    .present(presVal)
                    .presentCount(presCount)
                    .presentHours(presHrs)
                    .weekOff(wOff)
                    .leave(lve)
                    .ot(otVal)
                    .otHours(otHrs)
                    .otCount(otCnt)
                    .total(totActual)
                    .required(reqVal)
                    .difference(diff)
                    .isAlert(isAlert)
                    .status(status)
                    .statusLabel(statusLabel)
                    .build());

            sumPresent += presVal;
            sumPresentCount += presCount;
            sumPresentHours += presHrs;
            sumWeekOff += wOff;
            sumLeave += lve;
            sumOt += otVal;
            sumOtHours += otHrs;
            sumOtCount += otCnt;
            sumTotal += totActual;
            sumRequired += reqVal;
        }

        sumPresent = Math.round(sumPresent * 10.0) / 10.0;
        sumPresentHours = Math.round(sumPresentHours * 10.0) / 10.0;
        sumOt = Math.round(sumOt * 10.0) / 10.0;
        sumOtHours = Math.round(sumOtHours * 10.0) / 10.0;
        sumTotal = Math.round(sumTotal * 10.0) / 10.0;
        sumRequired = Math.round(sumRequired * 10.0) / 10.0;
        double sumDiff = Math.round((sumTotal - sumRequired) * 10.0) / 10.0;

        boolean divisionHasAlert = sumDiff < -0.05;
        String divStatus = divisionHasAlert ? "SHORTAGE" : (sumDiff > 0.05 ? "EXCESS" : "MET");
        String divStatusLabel = divisionHasAlert ? (sumDiff + " Shortage") : (sumDiff > 0.05 ? ("+" + sumDiff + " Excess") : "0 Met");

        RecruitmentAlertResponse.DepartmentRecruitmentItem totalRow = RecruitmentAlertResponse.DepartmentRecruitmentItem.builder()
                .departmentName("Total")
                .present(sumPresent)
                .presentCount(sumPresentCount)
                .presentHours(sumPresentHours)
                .weekOff(sumWeekOff)
                .leave(sumLeave)
                .ot(sumOt)
                .otHours(sumOtHours)
                .otCount(sumOtCount)
                .total(sumTotal)
                .required(sumRequired)
                .difference(sumDiff)
                .isAlert(divisionHasAlert)
                .status(divStatus)
                .statusLabel(divStatusLabel)
                .build();

        return RecruitmentAlertResponse.builder()
                .date(date)
                .formattedDate(formattedDate)
                .branches(branchOptions)
                .divisions(divisionOptions)
                .selectedBranchId(branchId)
                .selectedBranchName(selectedBranchName)
                .selectedDivisionId(effectiveDivisionId)
                .selectedDivisionName(selectedDivisionName)
                .hasRecruitmentAlert(divisionHasAlert)
                .totalShortageCount(divisionHasAlert ? Math.abs(sumDiff) : 0.0)
                .departmentRows(rows)
                .divisionTotal(totalRow)
                .build();
    }


    public TurnoverComparisonResponse getTurnoverComparisonAnalytics(
            String baseMonthStr, Integer branchId, Integer divisionId) {

        // 1. Determine 3-month window: month3, month2, month1 (base month)
        YearMonth m1;
        try {
            m1 = (baseMonthStr != null && !baseMonthStr.trim().isEmpty())
                    ? YearMonth.parse(baseMonthStr.trim())
                    : YearMonth.now();
        } catch (Exception e) {
            m1 = YearMonth.now();
        }
        YearMonth m2 = m1.minusMonths(1);
        YearMonth m3 = m1.minusMonths(2);

        LocalDate rangeStart = m3.atDay(1);
        LocalDate rangeEnd = m1.atEndOfMonth();

        DateTimeFormatter monthFmt = DateTimeFormatter.ofPattern("MMM yyyy");
        List<TurnoverComparisonResponse.MonthMeta> monthMetas = List.of(
                new TurnoverComparisonResponse.MonthMeta(m3.toString(), m3.format(monthFmt), "month3"),
                new TurnoverComparisonResponse.MonthMeta(m2.toString(), m2.format(monthFmt), "month2"),
                new TurnoverComparisonResponse.MonthMeta(m1.toString(), m1.format(monthFmt), "month1")
        );

        // 2. Load filter options
        List<MasterBranch> allBranches = branchRepository.findAll();
        List<TurnoverComparisonResponse.FilterOption> branchOptions = allBranches.stream()
                .map(b -> new TurnoverComparisonResponse.FilterOption(b.getBranchId(), b.getBranchName()))
                .sorted(Comparator.comparing(TurnoverComparisonResponse.FilterOption::getName))
                .collect(Collectors.toList());

        List<MasterCommonLookup> activeDivisions = lookupRepository.findByCategoryCodeAndIsActive("DIV", true);
        List<TurnoverComparisonResponse.FilterOption> divisionOptions = activeDivisions.stream()
                .map(d -> new TurnoverComparisonResponse.FilterOption(d.getLookupId(), d.getLookupValue()))
                .sorted(Comparator.comparing(TurnoverComparisonResponse.FilterOption::getName))
                .collect(Collectors.toList());

        // 3. Resolve selected division & branch
        Integer effectiveDivisionId = divisionId;
        if (effectiveDivisionId == null && !divisionOptions.isEmpty()) {
            effectiveDivisionId = divisionOptions.get(0).getId();
        }

        String selectedBranchName = null;
        if (branchId != null) {
            for (TurnoverComparisonResponse.FilterOption b : branchOptions) {
                if (b.getId().equals(branchId)) {
                    selectedBranchName = b.getName();
                    break;
                }
            }
        }

        String selectedDivisionName = null;
        if (effectiveDivisionId != null) {
            for (TurnoverComparisonResponse.FilterOption d : divisionOptions) {
                if (d.getId().equals(effectiveDivisionId)) {
                    selectedDivisionName = d.getName();
                    break;
                }
            }
        }

        // 4. Map known departments for this division
        Map<Integer, String> deptIdToNameMap = new LinkedHashMap<>();

        List<RequiredManPower> allRequired = requiredManPowerRepository.findAllActiveWithDetails();
        for (RequiredManPower r : allRequired) {
            Integer rDiv = (r.getDivision() != null) ? r.getDivision().getLookupId() : null;
            if (effectiveDivisionId == null || effectiveDivisionId.equals(rDiv)) {
                if (r.getDepartment() != null) {
                    deptIdToNameMap.putIfAbsent(r.getDepartment().getLookupId(), r.getDepartment().getLookupValue());
                }
            }
        }

        List<MasterWorkGrade> activeGrades = masterWorkGradeRepository.findByIsActive(1);
        for (MasterWorkGrade g : activeGrades) {
            if (g.getDivisionId() != null && (effectiveDivisionId == null || g.getDivisionId().intValue() == effectiveDivisionId)) {
                if (g.getDepartmentId() != null) {
                    Integer deptId = g.getDepartmentId().intValue();
                    String deptName = (g.getDepartment() != null) ? g.getDepartment().getLookupValue() : ("Dept " + deptId);
                    deptIdToNameMap.putIfAbsent(deptId, deptName);
                }
            }
        }

        if (deptIdToNameMap.isEmpty()) {
            List<MasterCommonLookup> allDepts = lookupRepository.findByCategoryCodeAndIsActive("DEPT", true);
            for (MasterCommonLookup d : allDepts) {
                deptIdToNameMap.put(d.getLookupId(), d.getLookupValue());
            }
        }

        // 5. Query joinings and exits between rangeStart and rangeEnd
        List<EmpJobDetail> joinings = empJobDetailRepository.findJoiningsBetweenDates(rangeStart, rangeEnd);
        List<EmpExitDetail> exits = empExitDetailRepository.findExitsBetweenDates(rangeStart, rangeEnd);

        // Aggregation: (deptId, monthKey) -> count
        Map<String, Integer> addNewCounts = new HashMap<>();
        for (EmpJobDetail jd : joinings) {
            if (branchId != null) {
                Integer bId = (jd.getBranch() != null) ? jd.getBranch().getBranchId() : null;
                if (bId == null || !bId.equals(branchId)) continue;
            }
            Integer divFk = (jd.getDivision() != null) ? jd.getDivision().getLookupId() : null;
            if (effectiveDivisionId != null && (divFk == null || !divFk.equals(effectiveDivisionId))) continue;

            Integer deptFk = (jd.getDepartment() != null) ? jd.getDepartment().getLookupId() : null;
            if (deptFk == null) continue;

            if (jd.getDepartment() != null) {
                deptIdToNameMap.putIfAbsent(deptFk, jd.getDepartment().getLookupValue());
            }

            LocalDate doj = jd.getDateOfJoining();
            if (doj != null) {
                String mKey = YearMonth.from(doj).toString();
                String key = deptFk + "_" + mKey;
                addNewCounts.put(key, addNewCounts.getOrDefault(key, 0) + 1);
            }
        }

        Map<String, Integer> leftCounts = new HashMap<>();
        for (EmpExitDetail ex : exits) {
            EmpJobDetail jd = (ex.getEmployee() != null) ? ex.getEmployee().getJobDetail() : null;
            if (jd == null) continue;

            if (branchId != null) {
                Integer bId = (jd.getBranch() != null) ? jd.getBranch().getBranchId() : null;
                if (bId == null || !bId.equals(branchId)) continue;
            }
            Integer divFk = (jd.getDivision() != null) ? jd.getDivision().getLookupId() : null;
            if (effectiveDivisionId != null && (divFk == null || !divFk.equals(effectiveDivisionId))) continue;

            Integer deptFk = (jd.getDepartment() != null) ? jd.getDepartment().getLookupId() : null;
            if (deptFk == null) continue;

            if (jd.getDepartment() != null) {
                deptIdToNameMap.putIfAbsent(deptFk, jd.getDepartment().getLookupValue());
            }

            LocalDate exitDate = ex.getLastWorkingDay();
            if (exitDate != null) {
                String mKey = YearMonth.from(exitDate).toString();
                String key = deptFk + "_" + mKey;
                leftCounts.put(key, leftCounts.getOrDefault(key, 0) + 1);
            }
        }

        // 6. Build department rows matching table in Image
        // dept. | month3 (add new, left) | month2 (add new, left) | month1 (add new, left)
        String k3 = m3.toString();
        String k2 = m2.toString();
        String k1 = m1.toString();

        List<TurnoverComparisonResponse.DepartmentTurnoverRow> rows = new ArrayList<>();
        int totM3Add = 0, totM3Left = 0;
        int totM2Add = 0, totM2Left = 0;
        int totM1Add = 0, totM1Left = 0;

        for (Map.Entry<Integer, String> entry : deptIdToNameMap.entrySet()) {
            Integer deptId = entry.getKey();
            String deptName = entry.getValue();

            int m3Add = addNewCounts.getOrDefault(deptId + "_" + k3, 0);
            int m3Left = leftCounts.getOrDefault(deptId + "_" + k3, 0);

            int m2Add = addNewCounts.getOrDefault(deptId + "_" + k2, 0);
            int m2Left = leftCounts.getOrDefault(deptId + "_" + k2, 0);

            int m1Add = addNewCounts.getOrDefault(deptId + "_" + k1, 0);
            int m1Left = leftCounts.getOrDefault(deptId + "_" + k1, 0);

            // If a department has a value, display that department in the table. Departments without any values should not be displayed.
            boolean hasValue = (m3Add > 0 || m3Left > 0 || m2Add > 0 || m2Left > 0 || m1Add > 0 || m1Left > 0);
            if (!hasValue) {
                continue;
            }

            rows.add(TurnoverComparisonResponse.DepartmentTurnoverRow.builder()
                    .departmentId(deptId)
                    .departmentName(deptName)
                    .month3AddNew(m3Add)
                    .month3Left(m3Left)
                    .month2AddNew(m2Add)
                    .month2Left(m2Left)
                    .month1AddNew(m1Add)
                    .month1Left(m1Left)
                    .build());

            totM3Add += m3Add;
            totM3Left += m3Left;
            totM2Add += m2Add;
            totM2Left += m2Left;
            totM1Add += m1Add;
            totM1Left += m1Left;
        }

        TurnoverComparisonResponse.DepartmentTurnoverRow totalRow = TurnoverComparisonResponse.DepartmentTurnoverRow.builder()
                .departmentName("Total")
                .month3AddNew(totM3Add)
                .month3Left(totM3Left)
                .month2AddNew(totM2Add)
                .month2Left(totM2Left)
                .month1AddNew(totM1Add)
                .month1Left(totM1Left)
                .build();

        return TurnoverComparisonResponse.builder()
                .baseMonth(m1.toString())
                .months(monthMetas)
                .branches(branchOptions)
                .divisions(divisionOptions)
                .selectedBranchId(branchId)
                .selectedBranchName(selectedBranchName)
                .selectedDivisionId(effectiveDivisionId)
                .selectedDivisionName(selectedDivisionName)
                .departmentRows(rows)
                .divisionTotal(totalRow)
                .build();
    }

}
