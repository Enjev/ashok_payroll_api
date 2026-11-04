package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendDecideStaging;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDecideStagingRepository;
import com.jeevantech.payroll.repository.tams.EmpOvertimeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A holiday worked a normal day goes straight into the register as HW; only a real deviation
 * (late in, early out) is raised for a person.
 */
@DisplayName("Corrections — a worked holiday")
class AttendanceDecideHolidayWorkedTest {

    private static final LocalDate DAY = LocalDate.of(2026, 8, 15);

    private AttendanceDecideService service;
    private EmpAttendDecideStagingRepository stagingRepository;
    private List<EmpAttendDecideStaging> saved;

    @BeforeEach
    void setUp() {
        stagingRepository = mock(EmpAttendDecideStagingRepository.class);
        service = new AttendanceDecideService(stagingRepository, mock(EmpAttendDailySummaryRepository.class),
                mock(OvertimeService.class), mock(EmpOvertimeRepository.class),
                mock(MonthlyAttendanceConsolidationService.class),
                OvertimeEligibilityPolicyFixtures.off());
        saved = new ArrayList<>();
        when(stagingRepository.save(any())).thenAnswer(inv -> {
            saved.add(inv.getArgument(0));
            return inv.getArgument(0);
        });
        when(stagingRepository.findByDailySummarySummaryId(any())).thenReturn(new ArrayList<>());
    }

    private static EmpAttendDailySummary day(String status, boolean late, boolean early) {
        return EmpAttendDailySummary.builder()
                .summaryId(9L)
                .employee(EmpMaster.builder().empNo("10535").build())
                .branch(MasterBranch.builder().branchId(1).build())
                .attendDate(DAY)
                .shift(MasterShift.builder().shiftId(1).shiftName("General-1").build())
                .status(status)
                .firstInTime(LocalTime.of(8, 0)).lastOutTime(LocalTime.of(17, 0))
                .totalWorkHours(new BigDecimal("8.00"))
                .overtimeMins(0).unworkedGapMins(0)
                .isLateEntry(late).isEarlyExit(early)
                .build();
    }

    private List<String> flags() {
        return saved.stream().map(EmpAttendDecideStaging::getFlagType).distinct().toList();
    }

    @Test
    @DisplayName("a clean worked holiday raises no correction")
    void cleanWorkedHolidayIsNotFlagged() {
        service.syncStagingForSummary(day("HOLIDAY_WORKED", false, false));
        assertThat(flags()).isEmpty();
    }

    @Test
    @DisplayName("a worked holiday with a late in raises only LATE_IN")
    void lateInOnlyRaisesLateIn() {
        service.syncStagingForSummary(day("HOLIDAY_WORKED", true, false));
        assertThat(flags()).containsExactly("LATE_IN");
    }

    @Test
    @DisplayName("an older approved decision does not overwrite a manually entered day")
    void staleDecisionDoesNotOverwriteManualEntry() {
        EmpAttendDecideStaging oldDecision = EmpAttendDecideStaging.builder()
                .flagType("HOLIDAY_PUNCH").decision("APPROVED")
                .decidedStatus("HOLIDAY").decidedInTime(LocalTime.of(18, 33))
                .build();
        when(stagingRepository.findByDailySummarySummaryId(any())).thenReturn(new ArrayList<>(List.of(oldDecision)));

        EmpAttendDailySummary manual = day("HOLIDAY_WORKED", false, false);
        manual.setIsManualOverride(true);
        manual.setFirstInTime(LocalTime.of(8, 45));
        manual.setLastOutTime(LocalTime.of(17, 45));

        service.syncStagingForSummary(manual);

        assertThat(manual.getStatus()).isEqualTo("HOLIDAY_WORKED");
        assertThat(manual.getFirstInTime()).isEqualTo(LocalTime.of(8, 45));
    }

    @Test
    @DisplayName("a holiday punch too short to count as worked still goes to a person")
    void shortHolidayPunchStillFlagged() {
        service.syncStagingForSummary(day("HOLIDAY", false, false));
        assertThat(flags()).containsExactly("HOLIDAY_PUNCH");
    }
}
