package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.entity.employee.EmpTaskAssignment;
import com.jeevantech.payroll.entity.employee.EmpTaskAssignmentMember;
import com.jeevantech.payroll.entity.master.MasterTask;
import com.jeevantech.payroll.repository.employee.EmpTaskAssignmentRepository;
import com.jeevantech.payroll.repository.master.MasterTaskRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Task team results per person")
class TaskPerformanceServiceTest {

    private static MasterTask task(int id, String name, int min, int max) {
        MasterTask t = new MasterTask();
        t.setTaskId(id);
        t.setTaskName(name);
        t.setMinPersons(min);
        t.setMaxPersons(max);
        return t;
    }

    private static EmpTaskAssignmentMember member(String empNo, String rating) {
        return EmpTaskAssignmentMember.builder().empNo(empNo).joinedAt(LocalTime.of(8, 0))
                .rating(rating == null ? null : new BigDecimal(rating)).build();
    }

    @Test
    @DisplayName("someone who worked within the estimate is not penalised for the team overrunning")
    void efficiencyUsesOwnHours() {
        EmpTaskAssignmentRepository teams = mock(EmpTaskAssignmentRepository.class);
        MasterTaskRepository tasks = mock(MasterTaskRepository.class);
        EmpTaskAssignmentMember shortStay = member("A", "8");
        shortStay.setTaskHours(new BigDecimal("1"));
        EmpTaskAssignmentMember fullStay = member("B", "8");
        fullStay.setTaskHours(new BigDecimal("6"));
        EmpTaskAssignment team = EmpTaskAssignment.builder()
                .id(3L).assignmentDate(LocalDate.of(2026, 9, 15)).startTime(LocalTime.of(8, 0))
                .estimatedHours(new BigDecimal("4")).workedHours(new BigDecimal("6")).teamRating(new BigDecimal("8"))
                .status("COMPLETED")
                .taskIds(new LinkedHashSet<>(List.of(1)))
                .members(new ArrayList<>(List.of(shortStay, fullStay)))
                .build();
        when(teams.findCompletedBetween(any(), any())).thenReturn(List.of(team));
        when(tasks.findAllById(any())).thenReturn(List.of(task(1, "Cleaning", 1, 4)));

        var out = new TaskPerformanceService(teams, tasks)
                .memberOutcomes(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30));

        // A: 1 h of a 4 h estimate, no penalty. B: 6 h, scaled by 4/6.
        assertThat(out).extracting(o -> o.empNo() + ":" + o.efficiencyPercent())
                .containsExactly("A:80.0", "B:53.3");
    }

    @Test
    @DisplayName("a person who left and rejoined counts once, with the rating they were given")
    void rejoinedPersonCountsOnce() {
        EmpTaskAssignmentRepository teams = mock(EmpTaskAssignmentRepository.class);
        MasterTaskRepository tasks = mock(MasterTaskRepository.class);
        EmpTaskAssignmentMember first = member("A", "6");
        EmpTaskAssignmentMember second = member("A", null);
        EmpTaskAssignment team = EmpTaskAssignment.builder()
                .id(2L).assignmentDate(LocalDate.of(2026, 9, 15)).startTime(LocalTime.of(8, 0))
                .estimatedHours(new BigDecimal("4")).workedHours(new BigDecimal("4")).teamRating(new BigDecimal("8"))
                .status("COMPLETED")
                .taskIds(new LinkedHashSet<>(List.of(1)))
                .members(new ArrayList<>(List.of(first, second, member("B", null))))
                .build();
        when(teams.findCompletedBetween(any(), any())).thenReturn(List.of(team));
        when(tasks.findAllById(any())).thenReturn(List.of(task(1, "Cleaning", 1, 4)));

        var out = new TaskPerformanceService(teams, tasks)
                .memberOutcomes(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30));

        assertThat(out).extracting(o -> o.empNo() + ":" + o.rating() + ":" + o.teamSize())
                .containsExactly("A:6:2", "B:8:2");
    }

    @Test
    @DisplayName("a supervisor's change to one person's rating moves only that person; the rest keep the team rating")
    void individualRatingOverridesTeamRating() {
        EmpTaskAssignmentRepository teams = mock(EmpTaskAssignmentRepository.class);
        MasterTaskRepository tasks = mock(MasterTaskRepository.class);
        EmpTaskAssignment team = EmpTaskAssignment.builder()
                .id(1L).assignmentDate(LocalDate.of(2026, 9, 15)).startTime(LocalTime.of(8, 0))
                .estimatedHours(new BigDecimal("4")).workedHours(new BigDecimal("6")).teamRating(new BigDecimal("8"))
                .status("COMPLETED")
                .taskIds(new LinkedHashSet<>(List.of(1, 2)))
                .members(new ArrayList<>(List.of(member("A", "8"), member("B", "4.5"), member("C", null))))
                .build();
        when(teams.findCompletedBetween(any(), any())).thenReturn(List.of(team));
        when(tasks.findAllById(any())).thenReturn(List.of(task(1, "Cleaning", 2, 4), task(2, "Gardening", 1, 3)));

        var out = new TaskPerformanceService(teams, tasks)
                .memberOutcomes(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30));

        assertThat(out).extracting(o -> o.empNo() + ":" + o.band() + ":" + o.efficiencyPercent())
                // 2 h over a 4 h estimate: each rating x 10 x 4/6
                .containsExactly("A:Good:53.3", "B:Bad:30.0", "C:Good:53.3");
        // two tasks: 2+1 to 4+3 people needed; three on the team is within it
        assertThat(out.get(0).expectedMin()).isEqualTo(3);
        assertThat(out.get(0).expectedMax()).isEqualTo(7);
        assertThat(out.get(0).headcountBand()).isEqualTo("Equal");
        assertThat(out.get(0).overrunHours()).hasToString("2.00");
        assertThat(out.get(0).taskNames()).isEqualTo("Cleaning, Gardening");
    }
}
