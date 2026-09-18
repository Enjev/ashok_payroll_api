package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.PunchRequest;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpPermission;
import com.jeevantech.payroll.entity.tams.EmpShiftRoster;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.master.MasterHolidayRepository;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendRawPunchRepository;
import com.jeevantech.payroll.repository.tams.EmpLeaveRequestRepository;
import com.jeevantech.payroll.repository.tams.EmpPermissionRepository;
import com.jeevantech.payroll.repository.tams.EmpShiftRosterRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

/**
 * Rigorous test suite for Night Shift (cross-midnight) and Early Morning Shift logics
 * configured for Ashok Textile Mills.
 */
@DisplayName("Night Shift and Early Morning Shift Logic Tests")
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NightAndEarlyMorningShiftLogicTest {

    @Mock private EmpMasterRepository empMasterRepository;
    @Mock private MasterBranchRepository branchRepository;
    @Mock private MasterShiftRepository shiftRepository;
    @Mock private MasterHolidayRepository holidayRepository;
    @Mock private EmpShiftRosterRepository shiftRosterRepository;
    @Mock private EmpAttendDailySummaryRepository dailySummaryRepository;
    @Mock private EmpAttendRawPunchRepository punchRepository;
    @Mock private EmpPermissionRepository permissionRepository;
    @Mock private EmpLeaveRequestRepository leaveRequestRepository;
    @Mock private EmpJobDetailRepository jobDetailRepository;
    @Mock private AttendanceDeviceRepository attendanceDeviceRepository;
    @Mock private PunchDirectionResolver punchDirectionResolver;
    @Mock private AttendanceDayResolver attendanceDayResolver;
    @Mock private AttendanceDecideService attendanceDecideService;

    @InjectMocks private AttendanceService attendanceService;

    private static final String NIGHT_EMP = "NIGHT_WORKER";
    private static final String MORNING_EMP = "MORNING_WORKER";
    private static final LocalDate MON = LocalDate.of(2026, 8, 17); // Monday
    private static final LocalDate TUE = LocalDate.of(2026, 8, 18); // Tuesday

    /** Ashok Textile Mills Shift-3 (Night): 22:00 -> 06:00, next-day, grace in 22:05, grace out 05:55 */
    private static final MasterShift SHIFT_3_NIGHT = MasterShift.builder()
            .shiftId(3).shiftCode("FS").shiftName("Shift-3")
            .startTime(LocalTime.of(22, 0)).endTime(LocalTime.of(6, 0)).isNextDay(true)
            .graceInTime(LocalTime.of(22, 5)).graceOutTime(LocalTime.of(5, 55))
            .earlyInMins(180).lateOutMins(45)
            .workDurationMins(480).breakDurationMins(0)
            .isActive(true).build();

    /** Ashok Textile Mills Shift-1 (Early Morning): 06:00 -> 14:00, grace in 06:05, grace out 13:55 */
    private static final MasterShift SHIFT_1_MORNING = MasterShift.builder()
            .shiftId(1).shiftCode("ds").shiftName("Shift-1")
            .startTime(LocalTime.of(6, 0)).endTime(LocalTime.of(14, 0)).isNextDay(false)
            .graceInTime(LocalTime.of(6, 5)).graceOutTime(LocalTime.of(13, 55))
            .earlyInMins(45).lateOutMins(45)
            .workDurationMins(480).breakDurationMins(0)
            .isActive(true).build();

    private MasterBranch branch;
    private EmpMaster nightEmployee;
    private EmpMaster morningEmployee;
    private final Map<String, EmpAttendDailySummary> storedSummaries = new HashMap<>();

    @BeforeEach
    void setUp() {
        AttendanceTestWiring.useRealResolvers(punchDirectionResolver, attendanceDayResolver,
                attendanceDeviceRepository, shiftRosterRepository, dailySummaryRepository);

        branch = MasterBranch.builder().branchId(1).branchName("Main Mill").build();

        nightEmployee = EmpMaster.builder().empNo(NIGHT_EMP).empName("Night Worker").status("ACTIVE").build();
        nightEmployee.setJobDetail(EmpJobDetail.builder().employee(nightEmployee).branch(branch).weekOffDay("SUNDAY").build());

        morningEmployee = EmpMaster.builder().empNo(MORNING_EMP).empName("Morning Worker").status("ACTIVE").build();
        morningEmployee.setJobDetail(EmpJobDetail.builder().employee(morningEmployee).branch(branch).weekOffDay("SUNDAY").build());

        lenient().when(empMasterRepository.findById(NIGHT_EMP)).thenReturn(Optional.of(nightEmployee));
        lenient().when(empMasterRepository.findById(MORNING_EMP)).thenReturn(Optional.of(morningEmployee));
        lenient().when(empMasterRepository.findByEmpNoWithJobDetail(NIGHT_EMP)).thenReturn(Optional.of(nightEmployee));
        lenient().when(empMasterRepository.findByEmpNoWithJobDetail(MORNING_EMP)).thenReturn(Optional.of(morningEmployee));
        lenient().when(branchRepository.findById(1)).thenReturn(Optional.of(branch));
        lenient().when(jobDetailRepository.findByEmployee_EmpNo(NIGHT_EMP)).thenReturn(Optional.of(nightEmployee.getJobDetail()));
        lenient().when(jobDetailRepository.findByEmployee_EmpNo(MORNING_EMP)).thenReturn(Optional.of(morningEmployee.getJobDetail()));
        lenient().when(holidayRepository.isHoliday(anyInt(), any())).thenReturn(false);
        lenient().when(leaveRequestRepository.findApprovedLeaveOnDate(anyString(), any())).thenReturn(Optional.empty());
        lenient().when(permissionRepository.findByEmployeeEmpNoAndReqDateAndStatus(anyString(), any(), anyString())).thenReturn(List.of());
        lenient().when(shiftRepository.findByIsActiveTrue()).thenReturn(List.of(SHIFT_3_NIGHT, SHIFT_1_MORNING));

        storedSummaries.clear();
        lenient().when(dailySummaryRepository.save(any(EmpAttendDailySummary.class))).thenAnswer(inv -> {
            EmpAttendDailySummary s = inv.getArgument(0);
            String key = s.getEmployee().getEmpNo() + "_" + s.getAttendDate();
            storedSummaries.put(key, s);
            return s;
        });

        lenient().when(dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(anyString(), any(LocalDate.class)))
                .thenAnswer(inv -> {
                    String key = inv.getArgument(0) + "_" + inv.getArgument(1);
                    return Optional.ofNullable(storedSummaries.get(key));
                });
    }

    private void rosterWorker(String empNo, EmpMaster emp, MasterShift shift, LocalDate from) {
        lenient().when(shiftRosterRepository.findCurrentRosterByEmployee(org.mockito.ArgumentMatchers.eq(empNo), any(LocalDate.class)))
                .thenReturn(Optional.of(EmpShiftRoster.builder()
                        .employee(emp).shift(shift).branch(branch)
                        .effectiveFrom(from.minusMonths(1)).build()));
    }

    private EmpAttendDailySummary recordPair(String empNo, LocalDateTime in, LocalDateTime out) {
        attendanceService.recordPunch(PunchRequest.builder()
                .empNo(empNo).branchId(1).punchDirection("IN")
                .punchTime(in).deviceId("GATE-IN-1").punchSource("BIOMETRIC").build());

        attendanceService.recordPunch(PunchRequest.builder()
                .empNo(empNo).branchId(1).punchDirection("OUT")
                .punchTime(out).deviceId("GATE-OUT-1").punchSource("BIOMETRIC").build());

        // Look up by summary
        return storedSummaries.values().stream()
                .filter(s -> s.getEmployee().getEmpNo().equals(empNo))
                .findFirst().orElse(null);
    }

    // =========================================================================
    // 1. NIGHT SHIFT SCENARIOS (Shift-3: 22:00 -> 06:00, Cross-Midnight)
    // =========================================================================
    @Nested
    @DisplayName("Night Shift (Shift-3: 22:00 to 06:00 Next Day)")
    class NightShiftTests {

        @BeforeEach
        void initNightRoster() {
            rosterWorker(NIGHT_EMP, nightEmployee, SHIFT_3_NIGHT, MON);
        }

        @Test
        @DisplayName("Case N1: Punctual Night Shift -> Stamped Monday, 8h Worked, Full Present")
        void testNightShift_Punctual_FullPresent() {
            LocalDateTime in = MON.atTime(22, 0);
            LocalDateTime out = TUE.atTime(6, 0);

            EmpAttendDailySummary s = recordPair(NIGHT_EMP, in, out);

            assertThat(s).isNotNull();
            assertThat(s.getAttendDate()).isEqualTo(MON);
            assertThat(s.getStatus()).isEqualTo("PRESENT");
            assertThat(s.getFirstInTime()).isEqualTo(LocalTime.of(22, 0));
            assertThat(s.getLastOutTime()).isEqualTo(LocalTime.of(6, 0));
            assertThat(s.getTotalWorkHours()).isEqualByComparingTo(new BigDecimal("8.00"));
            assertThat(s.getIsLateEntry()).isFalse();
            assertThat(s.getIsEarlyExit()).isFalse();
            assertThat(s.getOvertimeMins()).isZero();
        }

        @Test
        @DisplayName("Case N2: Early In Night Shift -> Within 180m buffer (21:15), Present, Not Late")
        void testNightShift_EarlyIn_Present() {
            LocalDateTime in = MON.atTime(21, 15);
            LocalDateTime out = TUE.atTime(6, 0);

            EmpAttendDailySummary s = recordPair(NIGHT_EMP, in, out);

            assertThat(s).isNotNull();
            assertThat(s.getAttendDate()).isEqualTo(MON);
            assertThat(s.getStatus()).isEqualTo("PRESENT");
            assertThat(s.getIsLateEntry()).isFalse();
            assertThat(s.getIsEarlyExit()).isFalse();
            assertThat(s.getTotalWorkHours()).isEqualByComparingTo(new BigDecimal("8.75")); // 8h 45m
        }

        @Test
        @DisplayName("Case N3: Late Arrival Night Shift -> In at 22:20, Out at 06:20 (completes 8h) -> isLateEntry true, PRESENT")
        void testNightShift_LateArrival_FlagsLateEntry() {
            LocalDateTime in = MON.atTime(22, 20);
            LocalDateTime out = TUE.atTime(6, 20);

            EmpAttendDailySummary s = recordPair(NIGHT_EMP, in, out);

            assertThat(s).isNotNull();
            assertThat(s.getAttendDate()).isEqualTo(MON);
            assertThat(s.getStatus()).isEqualTo("PRESENT");
            assertThat(s.getIsLateEntry()).isTrue();
            assertThat(s.getIsEarlyExit()).isFalse();
            assertThat(s.getTotalWorkHours()).isEqualByComparingTo(new BigDecimal("8.00")); // 480 mins
        }

        @Test
        @DisplayName("Case N4: Early Departure Night Shift -> Out at 05:40 Tuesday (7h 40m < 8h, leaves before 05:55 grace) -> HALF_DAY & isEarlyExit true")
        void testNightShift_EarlyDeparture_FlagsEarlyExit() {
            LocalDateTime in = MON.atTime(22, 0);
            LocalDateTime out = TUE.atTime(5, 40);

            EmpAttendDailySummary s = recordPair(NIGHT_EMP, in, out);

            assertThat(s).isNotNull();
            assertThat(s.getAttendDate()).isEqualTo(MON);
            assertThat(s.getStatus()).isEqualTo("HALF_DAY"); // Under 8h expected work -> half day
            assertThat(s.getIsLateEntry()).isFalse();
            assertThat(s.getIsEarlyExit()).isTrue();
            assertThat(s.getTotalWorkHours()).isEqualByComparingTo(new BigDecimal("7.67"));
        }

        @Test
        @DisplayName("Case N5: Night Shift Half Day -> In 22:00, Out 02:30 Tuesday (4.5h >= 4.0h floor) -> HALF_DAY")
        void testNightShift_HalfDay_ClearsFloor() {
            LocalDateTime in = MON.atTime(22, 0);
            LocalDateTime out = TUE.atTime(2, 30);

            EmpAttendDailySummary s = recordPair(NIGHT_EMP, in, out);

            assertThat(s).isNotNull();
            assertThat(s.getAttendDate()).isEqualTo(MON);
            assertThat(s.getStatus()).isEqualTo("HALF_DAY");
            assertThat(s.getIsEarlyExit()).isTrue();
            assertThat(s.getTotalWorkHours()).isEqualByComparingTo(new BigDecimal("4.50"));
        }

        @Test
        @DisplayName("Case N6: Night Shift Insufficient Hours -> In 22:00, Out 00:45 Tuesday (2.75h < 4.0h) -> ANOMALY")
        void testNightShift_InsufficientHours_BecomesAnomaly() {
            LocalDateTime in = MON.atTime(22, 0);
            LocalDateTime out = TUE.atTime(0, 45);

            EmpAttendDailySummary s = recordPair(NIGHT_EMP, in, out);

            assertThat(s).isNotNull();
            assertThat(s.getAttendDate()).isEqualTo(MON);
            assertThat(s.getStatus()).isEqualTo("ANOMALY");
            assertThat(s.getRequiresAction()).isTrue();
            assertThat(s.getActionType()).isEqualTo("INSUFFICIENT_HOURS");
        }

        @Test
        @DisplayName("Case N7: Night Shift Overtime -> Out 07:30 Tuesday (9.5h worked = 570m, 90m OT >= 60m threshold)")
        void testNightShift_Overtime() {
            LocalDateTime in = MON.atTime(22, 0);
            LocalDateTime out = TUE.atTime(7, 30);

            EmpAttendDailySummary s = recordPair(NIGHT_EMP, in, out);

            assertThat(s).isNotNull();
            assertThat(s.getAttendDate()).isEqualTo(MON);
            assertThat(s.getStatus()).isEqualTo("PRESENT");
            assertThat(s.getTotalWorkHours()).isEqualByComparingTo(new BigDecimal("9.50"));
            assertThat(s.getOvertimeMins()).isEqualTo(90);
        }

        @Test
        @DisplayName("Case N8: Night Shift Early Departure With Permission -> Out at 04:30 with approved Permission (04:30-06:00) excuses early exit")
        void testNightShift_PermissionExcusesEarlyExit() {
            lenient().when(permissionRepository.findByEmployeeEmpNoAndReqDateAndStatus(org.mockito.ArgumentMatchers.eq(NIGHT_EMP), any(), anyString()))
                    .thenReturn(List.of(EmpPermission.builder()
                            .reqType("PERMISSION").durationMins(90)
                            .fromTime(LocalTime.of(4, 30)).toTime(LocalTime.of(6, 0))
                            .status("APPROVED").build()));

            LocalDateTime in = MON.atTime(22, 0);
            LocalDateTime out = TUE.atTime(4, 30);

            EmpAttendDailySummary s = recordPair(NIGHT_EMP, in, out);

            assertThat(s).isNotNull();
            assertThat(s.getAttendDate()).isEqualTo(MON);
            assertThat(s.getStatus()).isEqualTo("PRESENT");
            assertThat(s.getIsEarlyExit()).isFalse(); // Excused by permission!
            assertThat(s.getTotalWorkHours()).isEqualByComparingTo(new BigDecimal("8.00")); // 6.5h attended + 1.5h perm = 8.0h
        }
    }

    // =========================================================================
    // 2. EARLY MORNING SHIFT SCENARIOS (Shift-1: 06:00 -> 14:00)
    // =========================================================================
    @Nested
    @DisplayName("Early Morning Shift (Shift-1: 06:00 to 14:00)")
    class EarlyMorningShiftTests {

        @BeforeEach
        void initMorningRoster() {
            rosterWorker(MORNING_EMP, morningEmployee, SHIFT_1_MORNING, TUE);
        }

        @Test
        @DisplayName("Case M1: Punctual Early Morning Shift -> 06:00 to 14:00, Full Present, 8h")
        void testEarlyMorning_Punctual_FullPresent() {
            LocalDateTime in = TUE.atTime(6, 0);
            LocalDateTime out = TUE.atTime(14, 0);

            EmpAttendDailySummary s = recordPair(MORNING_EMP, in, out);

            assertThat(s).isNotNull();
            assertThat(s.getAttendDate()).isEqualTo(TUE);
            assertThat(s.getStatus()).isEqualTo("PRESENT");
            assertThat(s.getIsLateEntry()).isFalse();
            assertThat(s.getIsEarlyExit()).isFalse();
            assertThat(s.getTotalWorkHours()).isEqualByComparingTo(new BigDecimal("8.00"));
        }

        @Test
        @DisplayName("Case M2: Pre-06:00 Early Arrival (05:25 AM) -> Claimed by Tuesday's Shift-1, Not Dropped on Monday")
        void testEarlyMorning_PreBoundaryArrival_0525AM() {
            LocalDateTime in = TUE.atTime(5, 25);
            LocalDateTime out = TUE.atTime(14, 0);

            EmpAttendDailySummary s = recordPair(MORNING_EMP, in, out);

            assertThat(s).isNotNull();
            assertThat(s.getAttendDate()).isEqualTo(TUE); // Crucial! Must NOT be Monday!
            assertThat(s.getStatus()).isEqualTo("PRESENT");
            assertThat(s.getFirstInTime()).isEqualTo(LocalTime.of(5, 25));
            assertThat(s.getIsLateEntry()).isFalse();
            assertThat(s.getTotalWorkHours()).isEqualByComparingTo(new BigDecimal("8.58")); // 515 mins
        }

        @Test
        @DisplayName("Case M3: Early Morning Late Arrival -> In at 06:25, Out at 14:25 (completes 8h) -> PRESENT, isLateEntry true")
        void testEarlyMorning_LateArrival_FlagsLateEntry() {
            LocalDateTime in = TUE.atTime(6, 25);
            LocalDateTime out = TUE.atTime(14, 25);

            EmpAttendDailySummary s = recordPair(MORNING_EMP, in, out);

            assertThat(s).isNotNull();
            assertThat(s.getAttendDate()).isEqualTo(TUE);
            assertThat(s.getStatus()).isEqualTo("PRESENT");
            assertThat(s.getIsLateEntry()).isTrue();
            assertThat(s.getIsEarlyExit()).isFalse();
            assertThat(s.getTotalWorkHours()).isEqualByComparingTo(new BigDecimal("8.00")); // 480 mins
        }

        @Test
        @DisplayName("Case M4: Early Morning Early Departure -> Out at 13:30 (7.5h < 8h, before grace 13:55) -> HALF_DAY, isEarlyExit true")
        void testEarlyMorning_EarlyDeparture_FlagsEarlyExit() {
            LocalDateTime in = TUE.atTime(6, 0);
            LocalDateTime out = TUE.atTime(13, 30);

            EmpAttendDailySummary s = recordPair(MORNING_EMP, in, out);

            assertThat(s).isNotNull();
            assertThat(s.getAttendDate()).isEqualTo(TUE);
            assertThat(s.getStatus()).isEqualTo("HALF_DAY"); // Under 8h expected work -> half day
            assertThat(s.getIsEarlyExit()).isTrue();
            assertThat(s.getTotalWorkHours()).isEqualByComparingTo(new BigDecimal("7.50"));
        }

        @Test
        @DisplayName("Case M5: Early Morning Half Day -> In 06:00, Out 10:30 (4.5h >= 4.0h) -> HALF_DAY")
        void testEarlyMorning_HalfDay_ClearsFloor() {
            LocalDateTime in = TUE.atTime(6, 0);
            LocalDateTime out = TUE.atTime(10, 30);

            EmpAttendDailySummary s = recordPair(MORNING_EMP, in, out);

            assertThat(s).isNotNull();
            assertThat(s.getAttendDate()).isEqualTo(TUE);
            assertThat(s.getStatus()).isEqualTo("HALF_DAY");
            assertThat(s.getIsEarlyExit()).isTrue();
            assertThat(s.getTotalWorkHours()).isEqualByComparingTo(new BigDecimal("4.50"));
        }

        @Test
        @DisplayName("Case M6: Early Morning Insufficient Hours -> In 06:00, Out 09:15 (3.25h < 4.0h) -> ANOMALY")
        void testEarlyMorning_InsufficientHours_BecomesAnomaly() {
            LocalDateTime in = TUE.atTime(6, 0);
            LocalDateTime out = TUE.atTime(9, 15);

            EmpAttendDailySummary s = recordPair(MORNING_EMP, in, out);

            assertThat(s).isNotNull();
            assertThat(s.getAttendDate()).isEqualTo(TUE);
            assertThat(s.getStatus()).isEqualTo("ANOMALY");
            assertThat(s.getActionType()).isEqualTo("INSUFFICIENT_HOURS");
        }

        @Test
        @DisplayName("Case M7: Early Morning Overtime -> In 06:00, Out 15:30 (9.5h worked = 570m, 90m OT >= 60m)")
        void testEarlyMorning_Overtime() {
            LocalDateTime in = TUE.atTime(6, 0);
            LocalDateTime out = TUE.atTime(15, 30);

            EmpAttendDailySummary s = recordPair(MORNING_EMP, in, out);

            assertThat(s).isNotNull();
            assertThat(s.getAttendDate()).isEqualTo(TUE);
            assertThat(s.getStatus()).isEqualTo("PRESENT");
            assertThat(s.getOvertimeMins()).isEqualTo(90);
            assertThat(s.getTotalWorkHours()).isEqualByComparingTo(new BigDecimal("9.50"));
        }

        @Test
        @DisplayName("Case M8: Early Morning Late Arrival With Permission -> In at 07:20 with approved Permission (06:00-07:30) excuses late entry")
        void testEarlyMorning_PermissionExcusesLateEntry() {
            lenient().when(permissionRepository.findByEmployeeEmpNoAndReqDateAndStatus(org.mockito.ArgumentMatchers.eq(MORNING_EMP), any(), anyString()))
                    .thenReturn(List.of(EmpPermission.builder()
                            .reqType("PERMISSION").durationMins(90)
                            .fromTime(LocalTime.of(6, 0)).toTime(LocalTime.of(7, 30))
                            .status("APPROVED").build()));

            LocalDateTime in = TUE.atTime(7, 20);
            LocalDateTime out = TUE.atTime(14, 0);

            EmpAttendDailySummary s = recordPair(MORNING_EMP, in, out);

            assertThat(s).isNotNull();
            assertThat(s.getAttendDate()).isEqualTo(TUE);
            assertThat(s.getStatus()).isEqualTo("PRESENT");
            assertThat(s.getIsLateEntry()).isFalse(); // Excused by morning permission!
            assertThat(s.getTotalWorkHours()).isEqualByComparingTo(new BigDecimal("8.17")); // 6h 40m + 90m perm = 8h 10m
        }
    }

    // =========================================================================
    // 3. OVERLAPPING BOUNDARY ARBITRATION (05:50 AM Simultaneous Punch)
    // =========================================================================
    @Nested
    @DisplayName("Overlapping Boundary Arbitration at 05:50 AM")
    class OverlappingBoundaryTests {

        @Test
        @DisplayName("Case B1: Simultaneous punches at 05:50 AM Tuesday -> OUT closes Monday Night Shift, IN opens Tuesday Morning Shift")
        void testSimultaneousPunchesAt0550AM_DisambiguatedByDirection() {
            // Night worker rostered on Monday Night Shift (22:00 -> 06:00)
            rosterWorker(NIGHT_EMP, nightEmployee, SHIFT_3_NIGHT, MON);
            // Morning worker rostered on Tuesday Morning Shift (06:00 -> 14:00)
            rosterWorker(MORNING_EMP, morningEmployee, SHIFT_1_MORNING, TUE);

            // Night worker punched IN Monday night at 21:50 (completing 8h at 05:50)
            attendanceService.recordPunch(PunchRequest.builder()
                    .empNo(NIGHT_EMP).branchId(1).punchDirection("IN")
                    .punchTime(MON.atTime(21, 50)).deviceId("GATE-1").punchSource("BIOMETRIC").build());

            // AT EXACTLY 05:50:00 AM ON TUESDAY:
            LocalDateTime exactSameTime = TUE.atTime(5, 50);

            // Night worker punches OUT to go home (closes Monday Night Shift)
            attendanceService.recordPunch(PunchRequest.builder()
                    .empNo(NIGHT_EMP).branchId(1).punchDirection("OUT")
                    .punchTime(exactSameTime).deviceId("GATE-1").punchSource("BIOMETRIC").build());

            // Morning worker punches IN to start work (opens Tuesday Morning Shift)
            attendanceService.recordPunch(PunchRequest.builder()
                    .empNo(MORNING_EMP).branchId(1).punchDirection("IN")
                    .punchTime(exactSameTime).deviceId("GATE-1").punchSource("BIOMETRIC").build());

            // Verify Night Worker
            EmpAttendDailySummary nightSummary = storedSummaries.get(NIGHT_EMP + "_" + MON);
            assertThat(nightSummary).isNotNull();
            assertThat(nightSummary.getAttendDate()).isEqualTo(MON); // Resolved to Monday!
            assertThat(nightSummary.getLastOutTime()).isEqualTo(LocalTime.of(5, 50));
            assertThat(nightSummary.getStatus()).isEqualTo("PRESENT"); // 21:50 -> 05:50 = 8h

            // Verify Morning Worker
            EmpAttendDailySummary morningSummary = storedSummaries.get(MORNING_EMP + "_" + TUE);
            assertThat(morningSummary).isNotNull();
            assertThat(morningSummary.getAttendDate()).isEqualTo(TUE); // Resolved to Tuesday!
            assertThat(morningSummary.getFirstInTime()).isEqualTo(LocalTime.of(5, 50));
            assertThat(morningSummary.getIsLateEntry()).isFalse(); // 05:50 is before 06:00
        }
    }
}
