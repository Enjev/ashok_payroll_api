package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.response.tams.ShiftRotationRunResponse;
import com.jeevantech.payroll.dto.response.tams.ShiftRotationStatusResponse;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpShiftRoster;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import com.jeevantech.payroll.repository.tams.EmpShiftRosterRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The rotation the mill actually runs: Shift-1 → Shift-3 → Shift-2 → Shift-1, handover on Monday,
 * with the two General shifts staying put.
 *
 * <p>The tests that matter most here are the ones proving an <em>invalid</em> loop moves nobody.
 * A half-applied rotation is worse than none — some crews advance, some do not, and two crews end
 * up on one shift while another goes unstaffed.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ShiftRotationServiceTest {

    @Mock private MasterShiftRepository shiftRepository;
    @Mock private EmpShiftRosterRepository rosterRepository;
    @Mock private com.jeevantech.payroll.service.process.PayrollPrerequisiteGuard prerequisiteGuard;
    @InjectMocks private ShiftRotationService service;

    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 7);
    private static final LocalDate TUESDAY = LocalDate.of(2026, 9, 8);

    private MasterShift shift1;  // 06:00–14:00
    private MasterShift shift2;  // 14:00–22:00
    private MasterShift shift3;  // 22:00–06:00 next day
    private MasterShift general; // fixed

    @BeforeEach
    void setUp() {
        shift1 = shift(1, "ds", "Shift-1", LocalTime.of(6, 0), LocalTime.of(14, 0), false);
        shift2 = shift(2, "HS", "Shift-2", LocalTime.of(14, 0), LocalTime.of(22, 0), false);
        shift3 = shift(3, "FS", "Shift-3", LocalTime.of(22, 0), LocalTime.of(6, 0), true);
        general = shift(4, "g1", "General-1", LocalTime.of(8, 30), LocalTime.of(17, 30), false);

        // Shift-1 → Shift-3 → Shift-2 → Shift-1
        makeRotational(shift1, shift3);
        makeRotational(shift3, shift2);
        makeRotational(shift2, shift1);

        when(shiftRepository.countByIsActiveTrue()).thenReturn(4L);
    }

    // ==================== loop validation ====================

    @Test
    void closedLoopOverEveryRotationalShift_isActive() {
        rotationalShifts(shift1, shift2, shift3);

        ShiftRotationStatusResponse status = service.buildStatus(MONDAY);

        assertThat(status.getValid()).isTrue();
        assertThat(status.getState()).isEqualTo(ShiftRotationStatusResponse.STATE_ACTIVE);
        assertThat(status.getRotationWeekday()).isEqualTo("MONDAY");
        assertThat(status.getProblems()).isEmpty();
        // Rendered in handover order from the lowest shift id.
        assertThat(status.getLoop()).extracting(ShiftRotationStatusResponse.LoopStep::getShiftName)
                .containsExactly("Shift-1", "Shift-3", "Shift-2");
        assertThat(status.getLoop()).extracting(ShiftRotationStatusResponse.LoopStep::getPassesOnToShiftName)
                .containsExactly("Shift-3", "Shift-2", "Shift-1");
    }

    @Test
    void deadEnd_isReportedAndNotActive() {
        shift2.setPassesOnToShiftId(null); // Shift-2's people would never move
        rotationalShifts(shift1, shift2, shift3);

        ShiftRotationStatusResponse status = service.buildStatus(MONDAY);

        assertThat(status.getValid()).isFalse();
        assertThat(status.getState()).isEqualTo(ShiftRotationStatusResponse.STATE_PENDING);
        assertThat(status.getProblems()).anySatisfy(p ->
                assertThat(p).contains("Shift-2").contains("no pass-on shift"));
        assertThat(status.getLoop()).isEmpty();
    }

    @Test
    void twoShiftsSharingATarget_isReported() {
        // Both Shift-1 and Shift-2 pass on to Shift-3: Shift-3 double-staffed, Shift-1 unstaffed.
        shift2.setPassesOnToShiftId(shift3.getShiftId());
        rotationalShifts(shift1, shift2, shift3);

        ShiftRotationStatusResponse status = service.buildStatus(MONDAY);

        assertThat(status.getValid()).isFalse();
        assertThat(status.getProblems()).anySatisfy(p ->
                assertThat(p).contains("More than one shift passes on to").contains("Shift-3"));
    }

    @Test
    void subLoopThatExcludesAShift_isReported() {
        // Shift-1 ⇄ Shift-3 closes after two, leaving Shift-2 off the loop entirely.
        shift1.setPassesOnToShiftId(shift3.getShiftId());
        shift3.setPassesOnToShiftId(shift1.getShiftId());
        shift2.setPassesOnToShiftId(shift1.getShiftId());
        rotationalShifts(shift1, shift2, shift3);

        ShiftRotationStatusResponse status = service.buildStatus(MONDAY);

        assertThat(status.getValid()).isFalse();
        assertThat(status.getProblems()).anySatisfy(p ->
                assertThat(p).contains("does not form one loop"));
    }

    @Test
    void disagreeingRotationDays_isReported() {
        shift3.setRotationWeekday(DayOfWeek.WEDNESDAY);
        rotationalShifts(shift1, shift2, shift3);

        ShiftRotationStatusResponse status = service.buildStatus(MONDAY);

        assertThat(status.getValid()).isFalse();
        assertThat(status.getProblems()).anySatisfy(p ->
                assertThat(p).contains("disagree on the rotation day"));
    }

    @Test
    void singleRotationalShift_isReported() {
        // A loop of one would rotate an employee onto the shift they are already on.
        rotationalShifts(shift1);
        shift1.setPassesOnToShiftId(shift1.getShiftId());

        ShiftRotationStatusResponse status = service.buildStatus(MONDAY);

        assertThat(status.getValid()).isFalse();
        assertThat(status.getProblems()).anySatisfy(p ->
                assertThat(p).contains("at least two shifts"));
    }

    @Test
    void noRotationalShifts_isNoRotationNotAnError() {
        rotationalShifts();

        ShiftRotationStatusResponse status = service.buildStatus(MONDAY);

        assertThat(status.getState()).isEqualTo(ShiftRotationStatusResponse.STATE_NO_ROTATION);
        assertThat(status.getProblems()).isEmpty();
        assertThat(status.getCanEnableRotation()).isTrue(); // 4 active shifts exist
    }

    // ==================== the run ====================

    @Test
    void onTheRotationDay_everybodyAdvancesOneStep() {
        rotationalShifts(shift1, shift2, shift3);
        List<EmpShiftRoster> live = List.of(
                roster(10, "E1", shift1, MONDAY.minusDays(7)),
                roster(11, "E2", shift2, MONDAY.minusDays(7)),
                roster(12, "E3", shift3, MONDAY.minusDays(7)));
        when(rosterRepository.findRotationalRostersLiveOn(MONDAY)).thenReturn(live);

        ShiftRotationRunResponse result = service.runRotation(MONDAY, false, false, "tester");

        assertThat(result.getExecuted()).isTrue();
        assertThat(result.getMovedCount()).isEqualTo(3);
        assertThat(result.getMoved())
                .extracting(m -> m.getFromShiftName() + "->" + m.getToShiftName())
                .containsExactlyInAnyOrder("Shift-1->Shift-3", "Shift-2->Shift-1", "Shift-3->Shift-2");

        // Two writes per employee: the live row closed the day before, a new open row from the day.
        ArgumentCaptor<EmpShiftRoster> saved = ArgumentCaptor.forClass(EmpShiftRoster.class);
        verify(rosterRepository, org.mockito.Mockito.times(6)).save(saved.capture());

        List<EmpShiftRoster> closed = saved.getAllValues().stream()
                .filter(r -> r.getRosterId() != null).toList();
        List<EmpShiftRoster> opened = saved.getAllValues().stream()
                .filter(r -> r.getRosterId() == null).toList();

        assertThat(closed).hasSize(3).allSatisfy(r ->
                assertThat(r.getEffectiveTo()).isEqualTo(MONDAY.minusDays(1)));
        assertThat(opened).hasSize(3).allSatisfy(r -> {
            assertThat(r.getEffectiveFrom()).isEqualTo(MONDAY);
            assertThat(r.getEffectiveTo()).isNull();   // exactly one open row per employee
            assertThat(r.getSource()).isEqualTo(EmpShiftRoster.SOURCE_ROTATION);
            assertThat(r.getIsLocked()).isFalse();
        });
    }

    @Test
    void offTheRotationDay_nothingHappens() {
        rotationalShifts(shift1, shift2, shift3);

        ShiftRotationRunResponse result = service.runRotation(TUESDAY, false, false, "tester");

        assertThat(result.getExecuted()).isFalse();
        assertThat(result.getMessage()).contains("not the rotation day");
        verify(rosterRepository, never()).save(any());
    }

    @Test
    void invalidLoop_movesNobodyAtAll() {
        shift2.setPassesOnToShiftId(null);
        rotationalShifts(shift1, shift2, shift3);

        ShiftRotationRunResponse result = service.runRotation(MONDAY, false, false, "tester");

        assertThat(result.getExecuted()).isFalse();
        assertThat(result.getMessage()).contains("did not run");
        verify(rosterRepository, never()).findRotationalRostersLiveOn(any());
        verify(rosterRepository, never()).save(any());
    }

    @Test
    void dryRun_reportsTheSameMovesAndWritesNothing() {
        rotationalShifts(shift1, shift2, shift3);
        when(rosterRepository.findRotationalRostersLiveOn(MONDAY))
                .thenReturn(List.of(roster(10, "E1", shift1, MONDAY.minusDays(7))));

        ShiftRotationRunResponse preview = service.runRotation(MONDAY, true, false, "tester");

        assertThat(preview.getDryRun()).isTrue();
        assertThat(preview.getMovedCount()).isEqualTo(1);
        assertThat(preview.getMoved().get(0).getToShiftName()).isEqualTo("Shift-3");
        verify(rosterRepository, never()).save(any());
    }

    @Test
    void rerunningTheSameDay_isANoOp() {
        rotationalShifts(shift1, shift2, shift3);
        when(rosterRepository.findRotationalRostersLiveOn(MONDAY))
                .thenReturn(List.of(roster(10, "E1", shift1, MONDAY.minusDays(7))));
        when(rosterRepository.existsRotationRowFor("E1", MONDAY)).thenReturn(true);

        ShiftRotationRunResponse result = service.runRotation(MONDAY, false, false, "tester");

        assertThat(result.getMovedCount()).isZero();
        assertThat(result.getSkipped()).singleElement()
                .satisfies(k -> assertThat(k.getReason()).contains("already rotated"));
        verify(rosterRepository, never()).save(any());
    }

    @Test
    void pinnedEmployee_staysPutWhileTheirTeamRotates() {
        rotationalShifts(shift1, shift2, shift3);
        EmpShiftRoster pinned = roster(10, "SUPERVISOR", shift1, MONDAY.minusDays(7));
        pinned.setIsLocked(true);
        when(rosterRepository.findRotationalRostersLiveOn(MONDAY))
                .thenReturn(List.of(pinned, roster(11, "E2", shift1, MONDAY.minusDays(7))));

        ShiftRotationRunResponse result = service.runRotation(MONDAY, false, false, "tester");

        assertThat(result.getMovedCount()).isEqualTo(1);
        assertThat(result.getMoved().get(0).getEmpNo()).isEqualTo("E2");
        assertThat(result.getSkipped()).singleElement().satisfies(k -> {
            assertThat(k.getEmpNo()).isEqualTo("SUPERVISOR");
            assertThat(k.getReason()).contains("pinned");
        });
    }

    @Test
    void assignedToday_isNotRotatedStraightBackOut() {
        // Closing a row that starts today at today-1 would invert its window, and the employee
        // would never work a single day of the shift they were just put on.
        rotationalShifts(shift1, shift2, shift3);
        when(rosterRepository.findRotationalRostersLiveOn(MONDAY))
                .thenReturn(List.of(roster(10, "E1", shift1, MONDAY)));

        ShiftRotationRunResponse result = service.runRotation(MONDAY, false, false, "tester");

        assertThat(result.getMovedCount()).isZero();
        assertThat(result.getSkipped()).singleElement()
                .satisfies(k -> assertThat(k.getReason()).contains("not rotated yet"));
        verify(rosterRepository, never()).save(any());
    }

    @Test
    void inactiveEmployee_isSkipped() {
        rotationalShifts(shift1, shift2, shift3);
        EmpShiftRoster r = roster(10, "LEFT", shift1, MONDAY.minusDays(7));
        r.getEmployee().setStatus("RELIEVED");
        when(rosterRepository.findRotationalRostersLiveOn(MONDAY)).thenReturn(List.of(r));

        ShiftRotationRunResponse result = service.runRotation(MONDAY, false, false, "tester");

        assertThat(result.getMovedCount()).isZero();
        assertThat(result.getSkipped()).singleElement()
                .satisfies(k -> assertThat(k.getReason()).contains("not active"));
    }

    @Test
    void force_runsTheHandoverOnANonRotationDay() {
        rotationalShifts(shift1, shift2, shift3);
        when(rosterRepository.findRotationalRostersLiveOn(TUESDAY))
                .thenReturn(List.of(roster(10, "E1", shift1, TUESDAY.minusDays(7))));

        ShiftRotationRunResponse result = service.runRotation(TUESDAY, false, true, "tester");

        assertThat(result.getExecuted()).isTrue();
        assertThat(result.getMovedCount()).isEqualTo(1);
    }

    // ==================== deactivation guard ====================

    @Test
    void deactivatingARotationalShift_isBlocked() {
        assertThatThrownBy(() -> service.assertNotInRotationLoop(shift1))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("part of the rotation loop");
    }

    @Test
    void deactivatingAShiftOthersPassOnTo_isBlocked() {
        when(shiftRepository.findActiveShiftsPassingOnTo(general.getShiftId()))
                .thenReturn(List.of(shift1));

        assertThatThrownBy(() -> service.assertNotInRotationLoop(general))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("pass employees on to it");
    }

    @Test
    void deactivatingAnUnrelatedFixedShift_isAllowed() {
        when(shiftRepository.findActiveShiftsPassingOnTo(general.getShiftId())).thenReturn(List.of());
        service.assertNotInRotationLoop(general); // does not throw
    }

    // ==================== peekAhead ====================

    @Test
    void peekAhead_walksTheLoopWithoutWriting() {
        rotationalShifts(shift1, shift2, shift3);

        assertThat(service.peekAhead(1, 1)).get().extracting(MasterShift::getShiftName).isEqualTo("Shift-3");
        assertThat(service.peekAhead(1, 2)).get().extracting(MasterShift::getShiftName).isEqualTo("Shift-2");
        assertThat(service.peekAhead(1, 3)).get().extracting(MasterShift::getShiftName).isEqualTo("Shift-1");
        verify(rosterRepository, never()).save(any());
    }

    // ==================== fixtures ====================

    private void rotationalShifts(MasterShift... shifts) {
        when(shiftRepository.findActiveRotationalShifts()).thenReturn(new ArrayList<>(List.of(shifts)));
        for (MasterShift s : shifts) {
            when(shiftRepository.findById(s.getShiftId())).thenReturn(Optional.of(s));
        }
    }

    private static MasterShift shift(int id, String code, String name,
                                     LocalTime start, LocalTime end, boolean nextDay) {
        return MasterShift.builder()
                .shiftId(id).shiftCode(code).shiftName(name)
                .startTime(start).endTime(end).isNextDay(nextDay)
                .isActive(true).isRotational(false)
                .workDurationMins(480).breakDurationMins(0)
                .build();
    }

    private static void makeRotational(MasterShift s, MasterShift passesOnTo) {
        s.setIsRotational(true);
        s.setRotationWeekday(DayOfWeek.MONDAY);
        s.setPassesOnToShiftId(passesOnTo.getShiftId());
    }

    private static EmpShiftRoster roster(int rosterId, String empNo, MasterShift shift, LocalDate from) {
        EmpMaster emp = new EmpMaster();
        emp.setEmpNo(empNo);
        emp.setEmpName("Employee " + empNo);
        emp.setStatus("ACTIVE");

        MasterBranch branch = new MasterBranch();
        branch.setBranchId(1);
        branch.setBranchName("Main");

        return EmpShiftRoster.builder()
                .rosterId(rosterId)
                .employee(emp)
                .shift(shift)
                .branch(branch)
                .effectiveFrom(from)
                .effectiveTo(null)
                .source(EmpShiftRoster.SOURCE_MANUAL)
                .isLocked(false)
                .build();
    }
}
