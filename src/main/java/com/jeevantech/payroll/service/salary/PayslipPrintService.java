package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.response.salary.PayslipPrintPlan;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.salary.EmpPayslipRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lays a month's payslips out for bulk printing: grouped by division, salary category or
 * accommodation, and ordered by employee number inside each group.
 *
 * <p>Only published payslips are included. A payslip flagged for review (negative net pay) is not
 * payable, so printing it into a stack of slips to hand out would be wrong; the number left out is
 * reported so it is never silent.</p>
 */
@Service
@RequiredArgsConstructor
public class PayslipPrintService {

    static final String UNASSIGNED = "Unassigned";
    private static final String PUBLISHED = "PUBLISHED";
    private static final DateTimeFormatter MONTH_LABEL = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    private final EmpPayslipRepository payslipRepository;

    @Transactional(readOnly = true)
    public PayslipPrintPlan plan(PayslipPrintFilter f) {
        YearMonth month = parseMonth(f.payMonth());
        String search = f.search() == null || f.search().isBlank()
                ? "" : "%" + f.search().trim().toLowerCase(Locale.ENGLISH) + "%";

        List<Object[]> rows = payslipRepository.printRows(f.payMonth(), f.branchId(), f.divisionId(),
                f.departmentId(), f.designationId(), f.salaryCategoryId(), f.accommodationId(), search);

        int excluded = 0;
        Map<String, List<PayslipPrintPlan.Row>> byGroup = new LinkedHashMap<>();
        for (Object[] r : rows) {
            if (!PUBLISHED.equals(r[11])) {
                excluded++;
                continue;
            }
            PayslipPrintPlan.Row row = new PayslipPrintPlan.Row(
                    (Long) r[0], (String) r[1], text(r[2]), text(r[3]),
                    orUnassigned(r[4]), orUnassigned(r[5]), orUnassigned(r[6]),
                    (BigDecimal) r[7], (BigDecimal) r[8], (BigDecimal) r[9], (BigDecimal) r[10]);
            String group = switch (f.grouping()) {
                case DIVISION -> row.division();
                case SALARY_CATEGORY -> row.salaryCategory();
                case ACCOMMODATION -> row.accommodation();
            };
            if (f.groups() != null && !f.groups().isEmpty() && !f.groups().contains(group)) continue;
            byGroup.computeIfAbsent(group, k -> new ArrayList<>()).add(row);
        }

        List<PayslipPrintPlan.Group> groups = new ArrayList<>();
        byGroup.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(GROUP_ORDER))
                .forEach(e -> {
                    List<PayslipPrintPlan.Row> sorted = new ArrayList<>(e.getValue());
                    sorted.sort(Comparator.comparing(PayslipPrintPlan.Row::empNo, EMP_NO_ORDER));
                    BigDecimal net = sorted.stream().map(x -> x.net() == null ? BigDecimal.ZERO : x.net())
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    groups.add(new PayslipPrintPlan.Group(e.getKey(), sorted.size(), net, sorted));
                });

        int total = groups.stream().mapToInt(PayslipPrintPlan.Group::count).sum();
        return new PayslipPrintPlan(month.toString(), month.format(MONTH_LABEL), f.grouping().name(),
                f.grouping().label(), total, excluded, groups);
    }

    /** Groups alphabetically, with the catch-all "Unassigned" last. */
    static final Comparator<String> GROUP_ORDER = (a, b) -> {
        boolean ua = UNASSIGNED.equals(a);
        boolean ub = UNASSIGNED.equals(b);
        if (ua != ub) return ua ? 1 : -1;
        return a.compareToIgnoreCase(b);
    };

    /**
     * Employee-number order: numbers compare as numbers, so 9999 comes before 10347 even though
     * it sorts after it as text. Equal-length numbers order exactly as they do as text.
     */
    static final Comparator<String> EMP_NO_ORDER = (a, b) -> {
        int i = 0;
        int j = 0;
        while (i < a.length() && j < b.length()) {
            char x = a.charAt(i);
            char y = b.charAt(j);
            if (Character.isDigit(x) && Character.isDigit(y)) {
                int si = i;
                int sj = j;
                while (i < a.length() && Character.isDigit(a.charAt(i))) i++;
                while (j < b.length() && Character.isDigit(b.charAt(j))) j++;
                BigDecimal na = new BigDecimal(a.substring(si, i));
                BigDecimal nb = new BigDecimal(b.substring(sj, j));
                int c = na.compareTo(nb);
                if (c != 0) return c;
            } else {
                int c = Character.compare(Character.toLowerCase(x), Character.toLowerCase(y));
                if (c != 0) return c;
                i++;
                j++;
            }
        }
        return Integer.compare(a.length() - i, b.length() - j);
    };

    private static YearMonth parseMonth(String payMonth) {
        try {
            return YearMonth.parse(payMonth);
        } catch (Exception e) {
            throw new ValidationException("Pay month must look like 2026-11");
        }
    }

    private static String text(Object o) {
        return o == null ? "" : o.toString();
    }

    private static String orUnassigned(Object o) {
        return o == null || o.toString().isBlank() ? UNASSIGNED : o.toString().trim();
    }
}
