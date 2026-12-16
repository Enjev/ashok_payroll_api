package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.response.tams.ShiftRotationRunResponse;
import com.jeevantech.payroll.dto.response.tams.ShiftRotationStatusResponse;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpShiftRoster;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import com.jeevantech.payroll.repository.tams.EmpShiftRosterRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Shift rotation.
 *
 * <h2>Where the state lives</h2>
 * The rotation rule is on the shift ({@code isRotational}, {@code rotationWeekday},
 * {@code passesOnToShiftId}) and an employee's position in it is their <em>current
 * {@code emp_shift_roster} row</em>. There is no separate schedule table and no crew table:
 * whoever is rostered on Shift-1 today <em>is</em> the Shift-1 crew, and the run advances
 * everybody one step together.
 *
 * <h2>What a run does</h2>
 * Two writes per employee — close the live roster row at {@code asOf - 1}, open a new one on
 * the pass-on shift from {@code asOf}. That keeps exactly one open row per employee, which is
 * what {@code findCurrentRosterByEmployee} requires, so nothing downstream of the roster changes.
 *
 * <h2>Why the loop is validated rather than trusted</h2>
 * A pass-on pointer per shift is easy to configure but cannot express "this is a valid rotation"
 * on its own: a chain that dead-ends strands a crew, and two shifts sharing a target leaves one
 * shift unstaffed and another double-staffed. {@link #getStatus()} walks the pointers and the run
 * refuses to start unless they close over every rotational shift — so a half-built loop is inert
 * rather than destructive, and an admin can configure it across several saves.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ShiftRotationService {

    private final com.jeevantech.payroll.service.process.PayrollPrerequisiteGuard prerequisiteGuard;
    private final MasterShiftRepository shiftRepository;
    private final EmpShiftRosterRepository rosterRepository;

    // ==================== Loop validation ====================

    @Transactional(readOnly = true)
    public ShiftRotationStatusResponse getStatus() {
        return buildStatus(LocalDate.now());
    }

    @Transactional(readOnly = true)
    public ShiftRotationStatusResponse buildStatus(LocalDate asOf) {
        List<MasterShift> rotational = shiftRepository.findActiveRotationalShifts();
        long totalActive = shiftRepository.countByIsActiveTrue();
        List<String> problems = new ArrayList<>();

        if (rotational.isEmpty()) {
            return ShiftRotationStatusResponse.builder()
                    .state(ShiftRotationStatusResponse.STATE_NO_ROTATION)
                    .valid(false)
                    .message(totalActive < 2
                            ? "Rotation needs at least two shifts. Create another shift first."
                            : "No shift is marked rotational. Employees stay on whichever shift they are assigned.")
                    .problems(problems)
                    .loop(List.of())
                    .rotationalShiftCount(0)
                    .totalActiveShiftCount((int) totalActive)
                    .canEnableRotation(totalActive >= 2)
                    .build();
        }

        Map<Integer, MasterShift> byId = rotational.stream()
                .collect(Collectors.toMap(MasterShift::getShiftId, Function.identity()));

        // A single rotational shift can only ever pass on to itself, which moves nobody.
        if (rotational.size() < 2) {
            problems.add("Only " + rotational.get(0).getShiftName()
                    + " is marked rotational. A rotation needs at least two shifts.");
        }

        // Dead ends, and pointers that leave the loop.
        for (MasterShift s : rotational) {
            Integer target = s.getPassesOnToShiftId();
            if (target == null) {
                problems.add(s.getShiftName() + " has no pass-on shift set.");
            } else if (!byId.containsKey(target)) {
                String targetName = shiftRepository.findById(target)
                        .map(MasterShift::getShiftName).orElse("shift #" + target);
                problems.add(s.getShiftName() + " passes on to " + targetName
                        + ", which is not an active rotational shift.");
            }
        }

        // Two shifts sharing a target: one shift ends up unstaffed, another double-staffed.
        Set<Integer> seenTargets = new HashSet<>();
        for (MasterShift s : rotational) {
            Integer target = s.getPassesOnToShiftId();
            if (target != null && byId.containsKey(target) && !seenTargets.add(target)) {
                String targetName = byId.get(target).getShiftName();
                problems.add("More than one shift passes on to " + targetName
                        + ". Each shift must be the target of exactly one other shift.");
            }
        }

        // One shared handover day. Staggered days would land two crews on the same shift.
        Set<DayOfWeek> weekdays = rotational.stream()
                .map(MasterShift::getRotationWeekday)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        DayOfWeek weekday = weekdays.size() == 1 ? weekdays.iterator().next() : null;

        List<String> missingWeekday = rotational.stream()
                .filter(s -> s.getRotationWeekday() == null)
                .map(MasterShift::getShiftName)
                .collect(Collectors.toList());
        if (!missingWeekday.isEmpty()) {
            problems.add("No rotation day set on: " + String.join(", ", missingWeekday) + ".");
        }
        if (weekdays.size() > 1) {
            problems.add("Rotational shifts disagree on the rotation day ("
                    + weekdays.stream().map(this::pretty).collect(Collectors.joining(", "))
                    + "). They must all share one day.");
        }

        // Walk the pointers. Only meaningful once every shift has a target inside the set.
        List<ShiftRotationStatusResponse.LoopStep> loop = new ArrayList<>();
        boolean everyTargetResolvable = rotational.stream()
                .allMatch(s -> s.getPassesOnToShiftId() != null && byId.containsKey(s.getPassesOnToShiftId()));

        if (everyTargetResolvable) {
            MasterShift start = rotational.get(0);
            Set<Integer> visited = new LinkedHashSet<>();
            MasterShift cursor = start;
            while (visited.add(cursor.getShiftId())) {
                cursor = byId.get(cursor.getPassesOnToShiftId());
            }
            if (visited.size() != rotational.size() || !cursor.getShiftId().equals(start.getShiftId())) {
                problems.add("The pass-on chain does not form one loop over all "
                        + rotational.size() + " rotational shifts — it closes after only "
                        + visited.size() + ". Every rotational shift must be on the same loop.");
            } else {
                MasterShift step = start;
                for (int i = 0; i < rotational.size(); i++) {
                    MasterShift target = byId.get(step.getPassesOnToShiftId());
                    loop.add(ShiftRotationStatusResponse.LoopStep.builder()
                            .shiftId(step.getShiftId())
                            .shiftCode(step.getShiftCode())
                            .shiftName(step.getShiftName())
                            .startTime(step.getStartTime())
                            .endTime(step.getEndTime())
                            .isNextDay(step.getIsNextDay())
                            .passesOnToShiftId(target.getShiftId())
                            .passesOnToShiftCode(target.getShiftCode())
                            .passesOnToShiftName(target.getShiftName())
                            .employeeCount(rosterRepository.countEmployeesOnShiftOn(step.getShiftId(), asOf))
                            .build());
                    step = target;
                }
            }
        }

        boolean valid = problems.isEmpty() && !loop.isEmpty() && weekday != null;

        return ShiftRotationStatusResponse.builder()
                .state(valid ? ShiftRotationStatusResponse.STATE_ACTIVE
                             : ShiftRotationStatusResponse.STATE_PENDING)
                .valid(valid)
                .rotationWeekday(weekday != null ? weekday.name() : null)
                .message(valid
                        ? "Rotation is active. " + rotational.size() + " shifts rotate every "
                          + pretty(weekday) + "."
                        : "Rotation is configured but not running yet — " + problems.size()
                          + (problems.size() == 1 ? " issue" : " issues") + " to resolve.")
                .problems(problems)
                .loop(valid ? loop : List.of())
                .rotationalShiftCount(rotational.size())
                .totalActiveShiftCount((int) totalActive)
                .canEnableRotation(totalActive >= 2)
                .build();
    }

    // ==================== The run ====================

    /**
     * Advance every rotating employee one step.
     *
     * @param asOf  first day on the new shift. Must be the configured rotation weekday unless
     *              {@code force} is set (which is how an admin previews an arbitrary date).
     * @param dryRun when true, resolves the whole move list and writes nothing.
     * @param force  bypass the weekday check only. The loop must still be valid.
     */
    @Transactional
    public ShiftRotationRunResponse runRotation(LocalDate asOf, boolean dryRun, boolean force, String actor) {
        LocalDate date = asOf != null ? asOf : LocalDate.now();
        ShiftRotationStatusResponse status = buildStatus(date);

        // A half-applied rotation is worse than none: some crews move, some do not, and two
        // crews end up on one shift. So an invalid loop declines the whole run.
        if (!Boolean.TRUE.equals(status.getValid())) {
            return declined(date, dryRun, ShiftRotationStatusResponse.STATE_NO_ROTATION.equals(status.getState())
                    ? status.getMessage()
                    : "Rotation did not run: " + String.join(" ", status.getProblems()));
        }

        DayOfWeek configured = DayOfWeek.valueOf(status.getRotationWeekday());
        if (!force && date.getDayOfWeek() != configured) {
            return declined(date, dryRun, "Nothing to do: " + pretty(date.getDayOfWeek())
                    + " is not the rotation day (" + pretty(configured) + ").");
        }

        Map<Integer, MasterShift> byId = shiftRepository.findActiveRotationalShifts().stream()
                .collect(Collectors.toMap(MasterShift::getShiftId, Function.identity()));

        List<EmpShiftRoster> live = rosterRepository.findRotationalRostersLiveOn(date);
        List<ShiftRotationRunResponse.Move> moved = new ArrayList<>();
        List<ShiftRotationRunResponse.Skip> skipped = new ArrayList<>();

        for (EmpShiftRoster roster : live) {
            MasterShift from = roster.getShift();
            String empNo = roster.getEmployee().getEmpNo();
            String empName = roster.getEmployee().getEmpName();

            if (Boolean.TRUE.equals(roster.getIsLocked())) {
                skipped.add(skip(empNo, empName, from, "pinned to this shift (locked)"));
                continue;
            }
            if (!"ACTIVE".equalsIgnoreCase(roster.getEmployee().getStatus())) {
                skipped.add(skip(empNo, empName, from, "employee is not active"));
                continue;
            }
            // Already advanced today. This is what makes a re-run a no-op rather than a
            // second step through the loop.
            if (rosterRepository.existsRotationRowFor(empNo, date)) {
                skipped.add(skip(empNo, empName, from, "already rotated for " + date));
                continue;
            }
            // The row starts today or later, so closing it at date-1 would invert its window.
            // A shift assigned today is left to serve its first day before rotating.
            if (!roster.getEffectiveFrom().isBefore(date)) {
                skipped.add(skip(empNo, empName, from,
                        "assigned to this shift on " + roster.getEffectiveFrom() + ", not rotated yet"));
                continue;
            }

            // Running for a past date must not rewrite a month that has already been paid.
            if (date.isBefore(LocalDate.now()) && prerequisiteGuard.hasRunBetween(empNo, date, null)) {
                skipped.add(skip(empNo, empName, from, "already in a payroll run from " + date));
                continue;
            }

            MasterShift to = byId.get(from.getPassesOnToShiftId());
            if (to == null) {
                // getStatus() already proved every target resolves, so this is unreachable in
                // practice; skipping rather than throwing keeps one bad shift from aborting the run.
                skipped.add(skip(empNo, empName, from, "pass-on shift is missing or inactive"));
                continue;
            }

            moved.add(ShiftRotationRunResponse.Move.builder()
                    .empNo(empNo).empName(empName)
                    .fromShiftId(from.getShiftId()).fromShiftCode(from.getShiftCode()).fromShiftName(from.getShiftName())
                    .toShiftId(to.getShiftId()).toShiftCode(to.getShiftCode()).toShiftName(to.getShiftName())
                    .effectiveFrom(date)
                    .build());

            if (!dryRun) {
                roster.setEffectiveTo(date.minusDays(1));
                rosterRepository.save(roster);

                rosterRepository.save(EmpShiftRoster.builder()
                        .employee(roster.getEmployee())
                        .shift(to)
                        .branch(roster.getBranch())
                        .effectiveFrom(date)
                        .effectiveTo(null)
                        .source(EmpShiftRoster.SOURCE_ROTATION)
                        .isLocked(false)
                        .build());
            }
        }

        if (!dryRun && !moved.isEmpty()) {
            log.info("Shift rotation for {} by {}: {} employees moved, {} skipped",
                    date, actor, moved.size(), skipped.size());
        }

        return ShiftRotationRunResponse.builder()
                .asOf(date)
                .dryRun(dryRun)
                .executed(true)
                .message(dryRun
                        ? "Preview for " + date + ": " + moved.size() + " employees would move, "
                          + skipped.size() + " skipped."
                        : moved.size() + " employees rotated on " + date + ", " + skipped.size() + " skipped.")
                .moved(moved)
                .skipped(skipped)
                .movedCount(moved.size())
                .skippedCount(skipped.size())
                .build();
    }

    /**
     * Resolve the shift an employee would be on after {@code steps} handovers from their
     * current one. Read-only: used by the UI to show the next few weeks without writing rows.
     */
    @Transactional(readOnly = true)
    public Optional<MasterShift> peekAhead(Integer fromShiftId, int steps) {
        Map<Integer, MasterShift> byId = shiftRepository.findActiveRotationalShifts().stream()
                .collect(Collectors.toMap(MasterShift::getShiftId, Function.identity()));
        MasterShift cursor = byId.get(fromShiftId);
        for (int i = 0; i < steps && cursor != null; i++) {
            cursor = byId.get(cursor.getPassesOnToShiftId());
        }
        return Optional.ofNullable(cursor);
    }

    /** Guard used by MasterShiftService before a shift is deactivated. */
    @Transactional(readOnly = true)
    public void assertNotInRotationLoop(MasterShift shift) {
        if (Boolean.TRUE.equals(shift.getIsRotational())) {
            throw new ValidationException("Cannot deactivate '" + shift.getShiftName()
                    + "': it is part of the rotation loop. Turn Rotational off for it first, "
                    + "and re-point whichever shift passes on to it.");
        }
        List<MasterShift> incoming = shiftRepository.findActiveShiftsPassingOnTo(shift.getShiftId());
        if (!incoming.isEmpty()) {
            throw new ValidationException("Cannot deactivate '" + shift.getShiftName() + "': "
                    + incoming.stream().map(MasterShift::getShiftName).collect(Collectors.joining(", "))
                    + " pass employees on to it. Re-point that shift first.");
        }
    }

    // ==================== helpers ====================

    private ShiftRotationRunResponse declined(LocalDate date, boolean dryRun, String message) {
        return ShiftRotationRunResponse.builder()
                .asOf(date).dryRun(dryRun).executed(false).message(message)
                .moved(List.of()).skipped(List.of()).movedCount(0).skippedCount(0)
                .build();
    }

    private ShiftRotationRunResponse.Skip skip(String empNo, String empName, MasterShift shift, String reason) {
        return ShiftRotationRunResponse.Skip.builder()
                .empNo(empNo).empName(empName)
                .shiftCode(shift != null ? shift.getShiftCode() : null)
                .reason(reason)
                .build();
    }

    private String pretty(DayOfWeek d) {
        if (d == null) return "—";
        String n = d.name();
        return n.charAt(0) + n.substring(1).toLowerCase();
    }
}
