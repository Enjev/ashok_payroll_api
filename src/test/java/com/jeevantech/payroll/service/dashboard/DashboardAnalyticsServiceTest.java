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
}
