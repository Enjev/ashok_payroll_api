package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.WeekOffReportResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Builds the Week Off report from the week off assigned on each active employee's job details. */
@Service
@RequiredArgsConstructor
public class WeekOffReportService {

    private static final List<String> DAYS = Arrays.stream(DayOfWeek.values())
            .map(d -> d.name()).toList();

    private final EmpJobDetailRepository jobDetailRepository;

    /**
     * @param day optional upper/lower-case day name; when given only employees off on that day are returned
     *            (the per-day summary is always computed over all filtered employees).
     */
    @Transactional(readOnly = true)
    public WeekOffReportResponse getReport(Integer branchId, Integer divisionId, Integer departmentId,
                                           Integer salaryCategoryId, String day, String searchTerm) {
        String pattern = StringUtils.hasText(searchTerm) ? "%" + searchTerm.trim().toLowerCase(Locale.ROOT) + "%" : null;
        List<EmpJobDetail> jobs = jobDetailRepository.findActiveForWeekOffReport(branchId, divisionId, departmentId, salaryCategoryId, pattern);

        Map<String, Integer> counts = new LinkedHashMap<>();
        DAYS.forEach(d -> counts.put(d, 0));
        int notAssigned = 0;
        List<WeekOffReportResponse.Row> rows = new ArrayList<>();
        String wanted = StringUtils.hasText(day) ? day.trim().toUpperCase(Locale.ROOT) : null;

        for (EmpJobDetail job : jobs) {
            List<String> days = parseDays(job.getWeekOffDay());
            if (days.isEmpty()) {
                notAssigned++;
            }
            days.forEach(d -> counts.merge(d, 1, Integer::sum));
            if (wanted != null && !days.contains(wanted)) {
                continue;
            }
            rows.add(WeekOffReportResponse.Row.builder()
                    .empNo(job.getEmployee().getEmpNo())
                    .empName(job.getEmployee().getEmpName())
                    .branchName(job.getBranch() != null ? job.getBranch().getBranchName() : null)
                    .divisionName(job.getDivision() != null ? job.getDivision().getLookupValue() : null)
                    .departmentName(job.getDepartment() != null ? job.getDepartment().getLookupValue() : null)
                    .designationName(job.getDesignation() != null ? job.getDesignation().getLookupValue() : null)
                    .categoryName(job.getSalaryCategory() != null ? job.getSalaryCategory().getCategoryName() : null)
                    .weekOff(StringUtils.hasText(job.getWeekOffDay()) ? job.getWeekOffDay().trim() : null)
                    .weekOffDays(days)
                    .build());
        }

        return WeekOffReportResponse.builder()
                .totalEmployees(jobs.size())
                .notAssigned(notAssigned)
                .summary(counts.entrySet().stream()
                        .map(e -> new WeekOffReportResponse.DaySummary(e.getKey(), e.getValue()))
                        .toList())
                .employees(rows)
                .build();
    }

    /** "Saturday, SUNDAY" -> [SATURDAY, SUNDAY]; unknown tokens are ignored; result is in week order. */
    static List<String> parseDays(String stored) {
        if (!StringUtils.hasText(stored)) {
            return List.of();
        }
        Set<String> found = Arrays.stream(stored.split(","))
                .map(s -> s.trim().toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet());
        return DAYS.stream().filter(found::contains).toList();
    }
}
