package com.jeevantech.payroll.service.dashboard;

import com.jeevantech.payroll.dto.response.dashboard.DashboardAnalyticsResponse;
import com.jeevantech.payroll.dto.response.dashboard.DashboardAnalyticsResponse.CardAnalyticsData;
import com.jeevantech.payroll.repository.employee.EmpExitDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMachineAssignmentRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpWorkGradeAssignmentRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import com.jeevantech.payroll.repository.master.MasterWorkGradeRepository;
import com.jeevantech.payroll.repository.master.RequiredManPowerRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DashboardAnalyticsServiceTest {

    @Mock
    private EmpMasterRepository empMasterRepository;

    @Mock
    private EntityManager entityManager;

    @Mock
    private MasterCommonLookupRepository lookupRepository;

    @Mock
    private EmpMachineAssignmentRepository assignmentRepository;

    @Mock
    private EmpWorkGradeAssignmentRepository gradeAssignmentRepository;

    @Mock
    private MasterWorkGradeRepository masterWorkGradeRepository;

    @Mock
    private MasterBranchRepository branchRepository;

    @Mock
    private MasterShiftRepository shiftRepository;

    @Mock
    private RequiredManPowerRepository requiredManPowerRepository;

    @Mock
    private EmpAttendDailySummaryRepository attendDailySummaryRepository;

    @Mock
    private EmpJobDetailRepository empJobDetailRepository;

    @Mock
    private EmpExitDetailRepository empExitDetailRepository;

    @InjectMocks
    private DashboardService dashboardService;

    @Test
    @DisplayName("resolveReferenceDate should parse valid date string")
    void testResolveReferenceDate_ValidDate() {
        LocalDate result = dashboardService.resolveReferenceDate("2026-09-15");
        assertEquals(LocalDate.of(2026, 9, 15), result);
    }

    @Test
    @DisplayName("resolveReferenceDate should fallback to DB max date or yesterday when empty")
    void testResolveReferenceDate_EmptyFallback() {
        Query mockQuery = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(mockQuery);
        when(mockQuery.getSingleResult()).thenReturn(java.sql.Date.valueOf(LocalDate.of(2026, 9, 14)));

        LocalDate result = dashboardService.resolveReferenceDate(null);
        assertEquals(LocalDate.of(2026, 9, 14), result);
    }

    @Test
    @DisplayName("normalizeDimension should correctly map all 8 supported dimension variants")
    void testNormalizeDimension() {
        assertEquals("gender", dashboardService.normalizeDimension(null));
        assertEquals("gender", dashboardService.normalizeDimension(""));
        assertEquals("gender", dashboardService.normalizeDimension("Gender Wise"));
        assertEquals("gender", dashboardService.normalizeDimension("gender-wise"));

        assertEquals("branch", dashboardService.normalizeDimension("branch"));
        assertEquals("branch", dashboardService.normalizeDimension("Branch Wise"));

        assertEquals("division", dashboardService.normalizeDimension("division"));
        assertEquals("division", dashboardService.normalizeDimension("division wise"));

        assertEquals("department", dashboardService.normalizeDimension("department"));
        assertEquals("department", dashboardService.normalizeDimension("Department-Wise"));

        assertEquals("salary_category", dashboardService.normalizeDimension("salary_category"));
        assertEquals("salary_category", dashboardService.normalizeDimension("salarycategory"));
        assertEquals("salary_category", dashboardService.normalizeDimension("salary category wise"));

        assertEquals("mother_tongue", dashboardService.normalizeDimension("mother_tongue"));
        assertEquals("mother_tongue", dashboardService.normalizeDimension("mothertongue"));

        assertEquals("accommodation", dashboardService.normalizeDimension("accommodation"));
        assertEquals("marital_status", dashboardService.normalizeDimension("marital_status"));
        assertEquals("marital_status", dashboardService.normalizeDimension("maritalstatus"));
    }

    @Test
    @DisplayName("getCardTitle should return human-readable titles for all 8 card keys")
    void testGetCardTitle() {
        assertEquals("Total Employee", DashboardService.getCardTitle("total_employee"));
        assertEquals("Present Employee on Previous Day", DashboardService.getCardTitle("present_previous_day"));
        assertEquals("Absent Employee on Previous Day", DashboardService.getCardTitle("absent_previous_day"));
        assertEquals("Week Off & Leave Employee on Previous Day", DashboardService.getCardTitle("week_off_leave_previous_day"));
        assertEquals("Total Employee - Continuous Absent > 5 Days", DashboardService.getCardTitle("continuous_absent_5"));
        assertEquals("Continuous Absent Employee > 3 Days", DashboardService.getCardTitle("continuous_absent_3"));
        assertEquals("Continuous Leave Employee > 3 Days", DashboardService.getCardTitle("continuous_leave_3"));
        assertEquals("Continuous Absent Employee > 10 Days", DashboardService.getCardTitle("continuous_absent_10"));
        assertEquals("custom_key", DashboardService.getCardTitle("custom_key"));
    }

    @Test
    @DisplayName("getCardAnalytics should execute native query and compute card items and total count")
    void testGetCardAnalytics_TotalEmployee() {
        Query mockQuery = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(mockQuery);

        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[]{"Male", 60L});
        rows.add(new Object[]{"Female", 40L});
        when(mockQuery.getResultList()).thenReturn(rows);

        CardAnalyticsData data = dashboardService.getCardAnalytics("total_employee", "gender", "2026-09-15");

        assertNotNull(data);
        assertEquals("total_employee", data.getCardKey());
        assertEquals("Total Employee", data.getTitle());
        assertEquals("gender", data.getDimension());
        assertEquals(100, data.getTotalCount());
        assertEquals(2, data.getItems().size());
        assertEquals("Male", data.getItems().get(0).getLabel());
        assertEquals(60, data.getItems().get(0).getCount());
        assertEquals("Female", data.getItems().get(1).getLabel());
        assertEquals(40, data.getItems().get(1).getCount());
    }

    @Test
    @DisplayName("getAnalyticsAll should generate all 8 cards for the requested dimension and reference date")
    void testGetAnalyticsAll() {
        Query mockQuery = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(mockQuery);

        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[]{"Male", 50L});
        rows.add(new Object[]{"Female", 50L});
        when(mockQuery.getResultList()).thenReturn(rows);

        DashboardAnalyticsResponse resp = dashboardService.getAnalyticsAll("gender", "2026-09-15");

        assertNotNull(resp);
        assertEquals(LocalDate.of(2026, 9, 15), resp.getReferenceDate());
        assertEquals("gender", resp.getDimension());
        assertEquals(8, resp.getCards().size());
        assertTrue(resp.getCards().containsKey("total_employee"));
        assertTrue(resp.getCards().containsKey("present_previous_day"));
        assertTrue(resp.getCards().containsKey("absent_previous_day"));
        assertTrue(resp.getCards().containsKey("week_off_leave_previous_day"));
        assertTrue(resp.getCards().containsKey("continuous_absent_5"));
        assertTrue(resp.getCards().containsKey("continuous_absent_3"));
        assertTrue(resp.getCards().containsKey("continuous_leave_3"));
        assertTrue(resp.getCards().containsKey("continuous_absent_10"));
    }

    @Test
    @DisplayName("Recruitment alert counts heads, week off and leave on their own; total is their sum; required sums the master")
    void testRecruitmentAlert_HeadCountRules() {
        LocalDate date = LocalDate.of(2026, 10, 9);
        com.jeevantech.payroll.entity.master.MasterCommonLookup div = com.jeevantech.payroll.entity.master.MasterCommonLookup.builder().lookupId(32).lookupValue("Made Ups").build();
        com.jeevantech.payroll.entity.master.MasterCommonLookup dept = com.jeevantech.payroll.entity.master.MasterCommonLookup.builder().lookupId(7).lookupValue("Checking").build();
        when(branchRepository.findAll()).thenReturn(List.of());
        when(lookupRepository.findByCategoryCodeAndIsActive("DIV", true)).thenReturn(List.of(div));

        com.jeevantech.payroll.entity.master.RequiredManPower req = new com.jeevantech.payroll.entity.master.RequiredManPower();
        req.setDivision(div);
        req.setDepartment(dept);
        req.setManPowerNeeded(4);
        req.setWeekoffManPower(2);
        req.setAbsentees(1);
        when(requiredManPowerRepository.findAllActiveWithDetails()).thenReturn(List.of(req));
        when(masterWorkGradeRepository.findActiveWithDivisionAndDepartment()).thenReturn(List.of());

        List<com.jeevantech.payroll.entity.tams.EmpAttendDailySummary> rows = new ArrayList<>();
        // 5 present with long hours (hours must not change the head count)
        for (int i = 0; i < 5; i++) rows.add(summary(div, dept, "PRESENT", null, "9.5"));
        rows.add(summary(div, dept, "HALF_DAY", null, "4"));
        rows.add(summary(div, dept, "WEEK_OFF", null, "0"));
        rows.add(summary(div, dept, "WEEK_OFF", null, "0"));
        rows.add(summary(div, dept, "PRESENT", "WORKED_ON_WEEKOFF", "8"));
        rows.add(summary(div, dept, "LEAVE", null, "0"));
        rows.add(summary(div, dept, "ABSENT", null, "0"));
        when(attendDailySummaryRepository.findAllByDateRangeLight(date, date)).thenReturn(rows);

        var resp = dashboardService.getRecruitmentAlertAnalytics(date, null, 32);

        assertEquals(1, resp.getDepartmentRows().size());
        var row = resp.getDepartmentRows().get(0);
        assertEquals(6.5, row.getPresent(), 0.001);   // 5 + 0.5 + 1
        assertEquals(3, row.getWeekOff());            // 2 week off + 1 who worked on week off
        assertEquals(1, row.getLeave());              // absent is not leave
        assertEquals(10.5, row.getTotal(), 0.001);    // present 6.5 + week off 3 + leave 1
        assertEquals(7.0, row.getRequired(), 0.001);  // 4 + 2 + 1
        assertEquals(3.5, row.getDifference(), 0.001);
    }

    @Test
    @DisplayName("Recruitment alert flags a shortage when total manpower is below required (34 vs 35)")
    void testRecruitmentAlert_ShortageIsFlagged() {
        LocalDate date = LocalDate.of(2026, 10, 9);
        com.jeevantech.payroll.entity.master.MasterCommonLookup div = com.jeevantech.payroll.entity.master.MasterCommonLookup.builder().lookupId(32).lookupValue("Spinning").build();
        com.jeevantech.payroll.entity.master.MasterCommonLookup dept = com.jeevantech.payroll.entity.master.MasterCommonLookup.builder().lookupId(9).lookupValue("Maintenance M/C").build();
        when(branchRepository.findAll()).thenReturn(List.of());
        when(lookupRepository.findByCategoryCodeAndIsActive("DIV", true)).thenReturn(List.of(div));
        com.jeevantech.payroll.entity.master.RequiredManPower req = new com.jeevantech.payroll.entity.master.RequiredManPower();
        req.setDivision(div);
        req.setDepartment(dept);
        req.setManPowerNeeded(35);
        when(requiredManPowerRepository.findAllActiveWithDetails()).thenReturn(List.of(req));
        when(masterWorkGradeRepository.findActiveWithDivisionAndDepartment()).thenReturn(List.of());

        List<com.jeevantech.payroll.entity.tams.EmpAttendDailySummary> rows = new ArrayList<>();
        for (int i = 0; i < 33; i++) rows.add(summary(div, dept, "PRESENT", null, "8"));
        rows.add(summary(div, dept, "WEEK_OFF", null, "0"));
        when(attendDailySummaryRepository.findAllByDateRangeLight(date, date)).thenReturn(rows);

        var resp = dashboardService.getRecruitmentAlertAnalytics(date, null, 32);
        var row = resp.getDepartmentRows().get(0);

        assertEquals(34.0, row.getTotal(), 0.001);
        assertEquals(35.0, row.getRequired(), 0.001);
        assertEquals(-1.0, row.getDifference(), 0.001);
        assertEquals("SHORTAGE", row.getStatus());
        assertTrue(row.getIsAlert(), "the JSON property the client reads (isAlert) must be set");
        assertTrue(resp.isHasRecruitmentAlert());
    }

    private com.jeevantech.payroll.entity.tams.EmpAttendDailySummary summary(
            com.jeevantech.payroll.entity.master.MasterCommonLookup div,
            com.jeevantech.payroll.entity.master.MasterCommonLookup dept,
            String status, String actionType, String hours) {
        com.jeevantech.payroll.entity.employee.EmpMaster emp = com.jeevantech.payroll.entity.employee.EmpMaster.builder().empNo("E" + System.nanoTime()).build();
        com.jeevantech.payroll.entity.employee.EmpJobDetail jd = com.jeevantech.payroll.entity.employee.EmpJobDetail.builder().division(div).department(dept).build();
        emp.setJobDetail(jd);
        return com.jeevantech.payroll.entity.tams.EmpAttendDailySummary.builder()
                .employee(emp).status(status).actionType(actionType)
                .totalWorkHours(new java.math.BigDecimal(hours)).build();
    }
}
