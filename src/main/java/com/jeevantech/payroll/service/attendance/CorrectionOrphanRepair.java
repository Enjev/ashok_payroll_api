package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendRawPunch;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendRawPunchRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

/**
 * Repairs days that an attendance record flags as "needs action" but that have no correction to act on.
 *
 * <p>Finalising a month looks at the flag on the daily record; Attendance Correction lists only rows in
 * the correction table. When the row is missing the two disagree: the month cannot be finalised and the
 * screen shows nothing to fix. Older days predate the correction screen, and a later punch-linking
 * repair left some days flagged with no punches at all.
 *
 * <p>Each flagged day is handled on its own, and only days with no open correction are looked at:
 * <ul>
 *   <li><b>CLEAR_EMPTY_MARKER</b>: an "unmatched punch" flag on a day with no punches linked to it.
 *       There is nothing to review, so the leftover flag is cleared (the day's status is not touched).</li>
 *   <li><b>RESYNC</b>: everything else. The normal correction sync runs for the day, which creates the
 *       correction a person has to decide, or clears the flag when the day no longer needs one.</li>
 * </ul>
 * Existing corrections (pending, edited, approved or rejected) are never rewritten: a day that has an
 * open one is not selected at all, and the sync leaves decided rows alone.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CorrectionOrphanRepair {

    public enum Action { CLEAR_EMPTY_MARKER, RESYNC }

    /** Pure rule, kept separate so it can be tested without a database. */
    public static Action classify(String actionType, boolean hasPunches) {
        if (!hasPunches && "UNMATCHED_PUNCH".equals(actionType)) return Action.CLEAR_EMPTY_MARKER;
        return Action.RESYNC;
    }

    public record Day(Long summaryId, String empNo, String empName, LocalDate date, String actionType, String status, Action action) {}

    public record Report(boolean applied, LocalDate startDate, LocalDate endDate, int days, int employees,
                         Map<String, Integer> byAction, Map<String, Integer> byFlag,
                         int cleared, int resynced, int failed, int stillFlaggedWithoutCorrection,
                         List<Day> items) {}

    /** Most days returned in the report; the counts always cover every day. */
    private static final int MAX_ITEMS = 2000;
    private static final int BATCH = 500;

    private final EmpAttendDailySummaryRepository dailySummaryRepository;
    private final EmpAttendRawPunchRepository rawPunchRepository;
    private final AttendanceDecideService decideService;

    /** @param apply false lists what would change and writes nothing */
    public Report run(LocalDate start, LocalDate end, boolean apply) {
        List<Day> days = plan(start, end);

        Map<String, Integer> byAction = new TreeMap<>();
        Map<String, Integer> byFlag = new TreeMap<>();
        Set<String> employees = new HashSet<>();
        for (Day d : days) {
            byAction.merge(d.action().name(), 1, Integer::sum);
            byFlag.merge(String.valueOf(d.actionType()), 1, Integer::sum);
            employees.add(d.empNo());
        }

        int cleared = 0, resynced = 0, failed = 0, still = days.size();
        if (apply) {
            still = 0;
            for (Day d : days) {
                try {
                    if (d.action() == Action.CLEAR_EMPTY_MARKER) {
                        clearMarker(d.summaryId());
                        cleared++;
                    } else {
                        decideService.syncStagingForSummaryId(d.summaryId());
                        resynced++;
                    }
                } catch (Exception ex) {
                    failed++;
                    log.error("Correction repair failed for summary {} ({} {}): {}",
                            d.summaryId(), d.empNo(), d.date(), ex.getMessage());
                }
            }
            still = dailySummaryRepository.findFlaggedWithoutOpenCorrection(start, end).size();
            log.info("Correction repair {}..{}: {} days, cleared {}, resynced {}, failed {}, still flagged without a correction {}",
                    start, end, days.size(), cleared, resynced, failed, still);
        }

        return new Report(apply, start, end, days.size(), employees.size(), byAction, byFlag,
                cleared, resynced, failed, still, days.stream().limit(MAX_ITEMS).toList());
    }

    private List<Day> plan(LocalDate start, LocalDate end) {
        List<Object[]> rows = dailySummaryRepository.findFlaggedWithoutOpenCorrection(start, end);
        Set<Long> withPunches = new HashSet<>();
        List<Long> ids = rows.stream().map(r -> (Long) r[0]).toList();
        for (int i = 0; i < ids.size(); i += BATCH) {
            List<Long> batch = ids.subList(i, Math.min(i + BATCH, ids.size()));
            for (EmpAttendRawPunch p : rawPunchRepository.findByDailySummaryIds(batch)) {
                withPunches.add(p.getDailySummary().getSummaryId());
            }
        }
        List<Day> out = new ArrayList<>();
        for (Object[] r : rows) {
            Long id = (Long) r[0];
            String actionType = (String) r[3];
            out.add(new Day(id, (String) r[1], (String) r[5], (LocalDate) r[2], actionType, (String) r[4],
                    classify(actionType, withPunches.contains(id))));
        }
        return out;
    }

    @Transactional
    void clearMarker(Long summaryId) {
        EmpAttendDailySummary d = dailySummaryRepository.findById(summaryId).orElseThrow();
        d.setRequiresAction(false);
        d.setIsResolved(true);
        d.setActionType(null);
        dailySummaryRepository.save(d);
    }
}
