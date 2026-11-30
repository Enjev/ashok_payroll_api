package com.jeevantech.payroll.service.process.readiness;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Runs every registered {@link ReadinessCheck} over a batch's members and shapes the report. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReadinessService {

    private final List<ReadinessCheck> checks;
    private final NamedParameterJdbcTemplate jdbc;

    public record EmployeeIssues(String empNo, String empName, List<ReadinessIssue> issues) {
        public boolean hasBlocker() {
            return issues.stream().anyMatch(i -> i.severity() == ReadinessIssue.Severity.BLOCKER);
        }
    }

    public record Report(String payMonth, int memberCount, int blockedEmployees, int blockerCount,
                         int warningCount, Map<String, Integer> blockersByArea, List<EmployeeIssues> employees) {
        public boolean clear() { return blockerCount == 0; }
    }

    public Report run(String payMonth, List<String> empNos) {
        List<ReadinessIssue> all = new ArrayList<>();
        ReadinessCheck.Context ctx = new ReadinessCheck.Context(payMonth, empNos);
        if (!empNos.isEmpty()) {
            for (ReadinessCheck c : checks) {
                try {
                    all.addAll(c.check(ctx));
                } catch (RuntimeException ex) {
                    // A check that cannot run must not read as "all clear": report it as a blocker for
                    // everyone so the batch cannot slip through on a silent failure.
                    log.error("Readiness check '{}' failed for {}: {}", c.area(), payMonth, ex.toString(), ex);
                    for (String emp : empNos) {
                        all.add(ReadinessIssue.blocker(emp, c.area(), "CHECK_FAILED",
                                "The '" + c.area() + "' check could not run (" + ex.getClass().getSimpleName() + "); "
                              + "tell support before continuing", null));
                    }
                }
            }
        }

        Map<String, String> names = names(empNos);
        Map<String, List<ReadinessIssue>> byEmp = new LinkedHashMap<>();
        for (ReadinessIssue i : all) byEmp.computeIfAbsent(i.empNo(), k -> new ArrayList<>()).add(i);

        List<EmployeeIssues> employees = new ArrayList<>();
        byEmp.forEach((emp, issues) -> {
            issues.sort(Comparator.comparing(ReadinessIssue::severity).thenComparing(ReadinessIssue::area));
            employees.add(new EmployeeIssues(emp, names.getOrDefault(emp, emp), issues));
        });
        employees.sort(Comparator.comparing(EmployeeIssues::empNo));

        int blockers = (int) all.stream().filter(i -> i.severity() == ReadinessIssue.Severity.BLOCKER).count();
        int blockedEmployees = (int) employees.stream().filter(EmployeeIssues::hasBlocker).count();
        Map<String, Integer> byArea = new LinkedHashMap<>();
        all.stream().filter(i -> i.severity() == ReadinessIssue.Severity.BLOCKER)
                .forEach(i -> byArea.merge(i.area(), 1, Integer::sum));
        return new Report(payMonth, empNos.size(), blockedEmployees, blockers, all.size() - blockers, byArea, employees);
    }

    private Map<String, String> names(List<String> empNos) {
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < empNos.size(); i += 1000) {
            jdbc.query("SELECT emp_no, emp_name FROM emp_master WHERE emp_no IN (:e)",
                    new MapSqlParameterSource("e", empNos.subList(i, Math.min(i + 1000, empNos.size()))),
                    rs -> { out.put(rs.getString(1), rs.getString(2)); });
        }
        return out;
    }
}
