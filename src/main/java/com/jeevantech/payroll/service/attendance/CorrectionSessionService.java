package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.response.tams.AttendanceDecideResponse;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendRawPunch;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendRawPunchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Adds each correction's work sessions to what the correction screen shows.
 *
 * <p>A day's first-in and last-out alone cannot explain a split day: 08:26 → 02:50 reads as eighteen
 * hours at work when it was two stints and a five-hour gap. The reviewer needs to see the stints,
 * how long each was, and the gap between them, and — when one stint has no punch-out — what the
 * day would be worth once they supply it. This reads the sessions from the day's linked taps with
 * the same reader rules the engine uses, so the screen and the register never disagree.
 *
 * <p>Read-only, and separate from the correction engine on purpose: it changes nothing a decision
 * does, it only shows the reviewer what they are deciding on.
 */
@Service
@RequiredArgsConstructor
public class CorrectionSessionService {

    /** Keeps each IN (...) list well under PostgreSQL's bind-parameter limit. */
    private static final int BATCH = 1000;

    private final EmpAttendRawPunchRepository punchRepository;
    private final EmpAttendDailySummaryRepository dailySummaryRepository;
    private final PunchDirectionResolver punchDirectionResolver;

    @Transactional(readOnly = true)
    public List<AttendanceDecideResponse> withSessions(List<AttendanceDecideResponse> records) {
        if (records == null || records.isEmpty()) return records;

        Set<Long> summaryIds = new LinkedHashSet<>();
        records.stream().map(AttendanceDecideResponse::getSummaryId).filter(Objects::nonNull)
                .forEach(summaryIds::add);
        if (summaryIds.isEmpty()) return records;

        Map<Long, List<EmpAttendRawPunch>> tapsOf = new HashMap<>();
        Map<Long, EmpAttendDailySummary> dayOf = new HashMap<>();
        for (List<Long> batch : batches(summaryIds)) {
            for (EmpAttendRawPunch p : punchRepository.findByDailySummaryIds(batch)) {
                tapsOf.computeIfAbsent(p.getDailySummary().getSummaryId(), k -> new ArrayList<>()).add(p);
            }
            dailySummaryRepository.findAllById(batch).forEach(d -> dayOf.put(d.getSummaryId(), d));
        }

        for (AttendanceDecideResponse r : records) {
            if (r.getSummaryId() == null) continue;
            WorkSessions.Day day = WorkSessions.of(
                    punchDirectionResolver.tapsOf(tapsOf.getOrDefault(r.getSummaryId(), List.of())));
            describe(r, day, dayOf.get(r.getSummaryId()));
        }
        return records;
    }

    static void describe(AttendanceDecideResponse r, WorkSessions.Day day, EmpAttendDailySummary summary) {
        List<AttendanceDecideResponse.WorkSessionView> views = new ArrayList<>(day.sessions().size());
        for (WorkSessions.Session s : day.sessions()) {
            views.add(AttendanceDecideResponse.WorkSessionView.builder()
                    .inTime(s.in()).outTime(s.out()).minutes((int) s.minutes()).build());
        }
        r.setSessions(views);
        r.setWorkedMins((int) day.workedMinutes());
        if (day.firstIn() != null && day.lastOut() != null && day.lastOut().isAfter(day.firstIn())) {
            r.setSpanMins((int) Duration.between(day.firstIn(), day.lastOut()).toMinutes());
        }

        if (summary != null) {
            r.setUnworkedGapMins(summary.getUnworkedGapMins());
            MasterShift shift = summary.getShift();
            r.setExpectedWorkMins(ShiftInferenceService.expectedWorkMins(shift));
            r.setBreakMins(shift != null && shift.getBreakDurationMins() != null ? shift.getBreakDurationMins() : 0);
        }
    }

    private static List<List<Long>> batches(Set<Long> ids) {
        List<List<Long>> out = new ArrayList<>();
        List<Long> current = new ArrayList<>(BATCH);
        for (Long id : ids) {
            current.add(id);
            if (current.size() == BATCH) {
                out.add(current);
                current = new ArrayList<>(BATCH);
            }
        }
        if (!current.isEmpty()) out.add(current);
        return out;
    }
}
