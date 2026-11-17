package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.entity.employee.EmpTaskAssignment;
import com.jeevantech.payroll.entity.employee.EmpTaskAssignmentMember;
import com.jeevantech.payroll.entity.master.MasterTask;
import com.jeevantech.payroll.repository.employee.EmpTaskAssignmentRepository;
import com.jeevantech.payroll.repository.master.MasterTaskRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Per-person results of completed task teams, in the same terms as machine work (efficiency %,
 * Bad/Good/Better, Low/Equal/High) so every consumer reads task output one way.
 *
 * <p>Efficiency is the rating, scaled down by any time over the estimate (see {@link TaskRatings}).
 * A person's rating is their own when the supervisor set or changed it; otherwise the team rating,
 * which completing the task copies to everyone.
 */
@Service
@RequiredArgsConstructor
public class TaskPerformanceService {

    private final EmpTaskAssignmentRepository assignmentRepository;
    private final MasterTaskRepository taskRepository;

    /** One person on one completed team. */
    public record MemberOutcome(Long assignmentId, LocalDate date, Long divisionId, Long departmentId,
                                String empNo, BigDecimal rating, BigDecimal efficiencyPercent, String band,
                                String taskNames, BigDecimal estimatedHours, BigDecimal workedHours, BigDecimal overrunHours,
                                BigDecimal teamRating,
                                int teamSize, int expectedMin, int expectedMax, String headcountBand,
                                String remarks) {}

    @Transactional(readOnly = true)
    public List<MemberOutcome> memberOutcomes(LocalDate from, LocalDate to) {
        List<EmpTaskAssignment> teams = assignmentRepository.findCompletedBetween(from, to);
        if (teams.isEmpty()) return List.of();

        Set<Integer> taskIds = teams.stream().flatMap(t -> t.getTaskIds().stream()).collect(Collectors.toSet());
        Map<Integer, MasterTask> tasks = taskRepository.findAllById(taskIds).stream()
                .collect(Collectors.toMap(MasterTask::getTaskId, t -> t));

        List<MemberOutcome> out = new ArrayList<>();
        for (EmpTaskAssignment team : teams) {
            int min = 0;
            int max = 0;
            List<String> names = new ArrayList<>();
            for (Integer id : team.getTaskIds()) {
                MasterTask t = tasks.get(id);
                if (t == null) continue;
                names.add(t.getTaskName());
                min += t.getMinPersons() != null ? t.getMinPersons() : 0;
                max += t.getMaxPersons() != null ? t.getMaxPersons() : 0;
            }
            // A person who left and rejoined has several stints on the team; they are one person here.
            Map<String, BigDecimal> ownRatings = new LinkedHashMap<>();
            Map<String, BigDecimal> ownHours = new HashMap<>();
            for (EmpTaskAssignmentMember m : team.getMembers()) {
                BigDecimal prev = ownRatings.get(m.getEmpNo());
                ownRatings.put(m.getEmpNo(), m.getRating() != null ? m.getRating() : prev);
                if (m.getTaskHours() != null) ownHours.merge(m.getEmpNo(), m.getTaskHours(), BigDecimal::add);
            }
            int size = ownRatings.size();
            String headcount = TaskRatings.headcountBand(size, min, max);
            String taskNames = String.join(", ", names);
            for (Map.Entry<String, BigDecimal> member : ownRatings.entrySet()) {
                BigDecimal rating = member.getValue() != null ? member.getValue() : team.getTeamRating();
                // The overrun penalty looks at the time this person spent, not the whole team's elapsed
                // time: someone who joined for an hour of a long task is not penalised for the rest.
                BigDecimal own = ownHours.get(member.getKey());
                BigDecimal workedForPerson = own != null && own.signum() > 0 ? own : team.getWorkedHours();
                BigDecimal efficiency = TaskRatings.efficiencyPercent(rating, team.getEstimatedHours(), workedForPerson);
                out.add(new MemberOutcome(team.getId(), team.getAssignmentDate(), team.getDivisionId(),
                        team.getDepartmentId(), member.getKey(), rating, efficiency,
                        TaskRatings.band(efficiency), taskNames, team.getEstimatedHours(), team.getWorkedHours(),
                        TaskRatings.overrunHours(team.getEstimatedHours(), team.getWorkedHours()),
                        team.getTeamRating(), size, min, max, headcount, team.getRemarks()));
            }
        }
        return out;
    }
}
