package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterHoliday;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.master.MasterHolidayRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * Leave day counting: working days only. Week of 5 Oct 2026: Mon 5 ... Fri 9, Sat 10, Sun 11, Mon 12, Tue 13.
 * The employee's week-off is Sunday unless a test says otherwise.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Leave days - working days only")
class LeaveDayCountTest {

    private static final LocalDate MON = LocalDate.of(2026, 10, 5);
    private static final LocalDate WED = LocalDate.of(2026, 10, 7);
    private static final LocalDate FRI = LocalDate.of(2026, 10, 9);
    private static final LocalDate SAT = LocalDate.of(2026, 10, 10);
    private static final LocalDate SUN = LocalDate.of(2026, 10, 11);
    private static final LocalDate NEXT_MON = LocalDate.of(2026, 10, 12);
    private static final LocalDate NEXT_TUE = LocalDate.of(2026, 10, 13);

    @Mock private EmpJobDetailRepository jobDetailRepository;
    @Mock private MasterHolidayRepository holidayRepository;
    @InjectMocks private LeaveRequestService service;

    private EmpJobDetail job;
    private List<MasterHoliday> holidays = List.of();

    @BeforeEach
    void setUp() {
        job = new EmpJobDetail();
        job.setWeekOffDay("SUNDAY");
        job.setBranch(MasterBranch.builder().branchId(1).build());
        when(jobDetailRepository.findByEmployee_EmpNo("E1")).thenAnswer(i -> Optional.of(job));
        when(holidayRepository.findByBranchAndDateRange(eq(1), any(), any())).thenAnswer(i -> holidays);
    }

    private BigDecimal days(LocalDate from, LocalDate to, String fromP, String toP) {
        return service.calculateLeaveDays("E1", from, to, fromP, toP);
    }

    private static MasterHoliday holiday(LocalDate date, boolean restricted) {
        return MasterHoliday.builder().holidayDate(date).holidayName("H").isRestrictedHoliday(restricted).build();
    }

    @Test
    @DisplayName("Friday to Monday over a Sunday week-off charges 3 days")
    void weekOffInsideRange() {
        assertThat(days(FRI, NEXT_MON, "FULL", "FULL")).isEqualByComparingTo("3");
        assertThat(days(FRI, NEXT_TUE, "FULL", "FULL")).isEqualByComparingTo("4");
    }

    @Test
    @DisplayName("A public holiday inside the range is not charged")
    void holidayInsideRange() {
        holidays = List.of(holiday(WED, false));
        assertThat(days(MON, FRI, "FULL", "FULL")).isEqualByComparingTo("4");
    }

    @Test
    @DisplayName("A restricted (optional) holiday is still charged")
    void restrictedHolidayStillCounts() {
        holidays = List.of(holiday(WED, true));
        assertThat(days(MON, FRI, "FULL", "FULL")).isEqualByComparingTo("5");
    }

    @Test
    @DisplayName("Range starting or ending on the week-off day")
    void startsOrEndsOnOffDay() {
        assertThat(days(SUN, NEXT_TUE, "FULL", "FULL")).isEqualByComparingTo("2");
        assertThat(days(FRI, SUN, "FULL", "FULL")).isEqualByComparingTo("2");
    }

    @Test
    @DisplayName("Half days count 0.5; a half day on an off day charges nothing extra")
    void halfDays() {
        assertThat(days(MON, MON, "FIRST_HALF", "FIRST_HALF")).isEqualByComparingTo("0.5");
        assertThat(days(MON, WED, "SECOND_HALF", "FIRST_HALF")).isEqualByComparingTo("2");
        assertThat(days(MON, WED, "SECOND_HALF", "FULL")).isEqualByComparingTo("2.5");
        // starts on the off Sunday with a half-day portion: that day is not working, nothing to halve
        assertThat(days(SUN, NEXT_TUE, "SECOND_HALF", "FULL")).isEqualByComparingTo("2");
    }

    @Test
    @DisplayName("Single working day is 1")
    void singleWorkingDay() {
        assertThat(days(WED, WED, "FULL", "FULL")).isEqualByComparingTo("1");
    }

    @Test
    @DisplayName("A range that is entirely week-off/holiday charges 0 and gives a clear message")
    void zeroWorkingDays() {
        assertThat(days(SUN, SUN, "FULL", "FULL")).isEqualByComparingTo("0");
        holidays = List.of(holiday(SAT, false));
        assertThat(days(SAT, SUN, "FULL", "FULL")).isEqualByComparingTo("0");

        LeaveRequestService.LeaveDaysResponse r = service.previewLeaveDays("E1", SAT, SUN, "FULL", "FULL");
        assertThat(r.numberOfDays()).isEqualByComparingTo("0");
        assertThat(r.calendarDays()).isEqualTo(2);
        assertThat(r.message()).isEqualTo(LeaveRequestService.NO_WORKING_DAYS_MESSAGE);
    }

    @Test
    @DisplayName("Two week-off days (Saturday,Sunday)")
    void twoWeekOffDays() {
        job.setWeekOffDay("SATURDAY, SUNDAY");
        assertThat(days(FRI, NEXT_MON, "FULL", "FULL")).isEqualByComparingTo("2");
    }

    @Test
    @DisplayName("No job detail or no week-off means every day counts")
    void noWeekOff() {
        job.setWeekOffDay(null);
        assertThat(days(FRI, NEXT_MON, "FULL", "FULL")).isEqualByComparingTo("4");
        when(jobDetailRepository.findByEmployee_EmpNo("E1")).thenReturn(Optional.empty());
        assertThat(days(FRI, NEXT_MON, "FULL", "FULL")).isEqualByComparingTo("4");
    }

    @Test
    @DisplayName("To date before from date is refused")
    void reversedRange() {
        assertThatThrownBy(() -> days(WED, MON, "FULL", "FULL")).isInstanceOf(ValidationException.class);
    }
}
