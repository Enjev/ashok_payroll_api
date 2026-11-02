package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpOvertime;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class EmpOvertimeRepositoryCustomImpl implements EmpOvertimeRepositoryCustom {

    private static final String DATA_SELECT = "SELECT o FROM EmpOvertime o " +
            "JOIN FETCH o.employee e " +
            "JOIN FETCH o.branch b " +
            "LEFT JOIN FETCH o.approver " +
            "LEFT JOIN FETCH e.jobDetail jd " +
            "LEFT JOIN FETCH jd.department dept " +
            "LEFT JOIN FETCH jd.division divn " +
            "LEFT JOIN FETCH jd.designation desig ";

    private static final String COUNT_SELECT = "SELECT count(o) FROM EmpOvertime o " +
            "LEFT JOIN o.employee e " +
            "LEFT JOIN o.branch b " +
            "LEFT JOIN e.jobDetail jd ";

    private static final String SUMMARY_SELECT =
            "SELECT o.status, COUNT(o), COALESCE(SUM(o.otMinutes), 0) FROM EmpOvertime o " +
            "LEFT JOIN o.employee e " +
            "LEFT JOIN o.branch b " +
            "LEFT JOIN e.jobDetail jd ";

    @PersistenceContext
    private EntityManager em;

    @Override
    @SuppressWarnings("unchecked")
    public Page<EmpOvertime> findByFilters(
            String search, String status, Integer divisionId, Integer departmentId, Integer designationId,
            Integer branchId, LocalDate startDate, LocalDate endDate, Pageable pageable) {
        Map<String, Object> params = new HashMap<>();
        String where = where(params, search, status, divisionId, departmentId, designationId, branchId,
                startDate, endDate);

        Query data = bind(em.createQuery(DATA_SELECT + where
                + "ORDER BY o.overtimeDate ASC, divn.lookupValue ASC, dept.lookupValue ASC, e.empNo ASC, o.overtimeId ASC"),
                params);
        if (pageable.isPaged()) {
            data.setFirstResult((int) pageable.getOffset());
            data.setMaxResults(pageable.getPageSize());
        }
        List<EmpOvertime> content = data.getResultList();

        long total;
        if (pageable.isPaged() && content.size() < pageable.getPageSize()
                && (!content.isEmpty() || pageable.getOffset() == 0)) {
            // A short page is the last one, so the total is already known without a count query.
            total = pageable.getOffset() + content.size();
        } else {
            total = (Long) bind(em.createQuery(COUNT_SELECT + where), params).getSingleResult();
        }
        return new PageImpl<>(content, pageable, total);
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Object[]> summarizeByFilters(
            String search, String status, Integer divisionId, Integer departmentId, Integer designationId,
            Integer branchId, LocalDate startDate, LocalDate endDate) {
        Map<String, Object> params = new HashMap<>();
        String where = where(params, search, status, divisionId, departmentId, designationId, branchId,
                startDate, endDate);
        return bind(em.createQuery(SUMMARY_SELECT + where + "GROUP BY o.status"), params).getResultList();
    }

    /** WHERE clause (with trailing space) carrying only the supplied filters; empty when there are none. */
    private static String where(Map<String, Object> params, String search, String status, Integer divisionId,
                                Integer departmentId, Integer designationId, Integer branchId,
                                LocalDate startDate, LocalDate endDate) {
        StringBuilder sb = new StringBuilder();
        String joiner = "WHERE ";
        if (search != null && !search.isBlank()) {
            String term = search.trim();
            if (term.chars().allMatch(Character::isDigit)) {
                sb.append(joiner).append("e.empNo LIKE :searchRaw ");
            } else {
                sb.append(joiner).append("(LOWER(e.empName) LIKE :searchLower OR e.empNo LIKE :searchRaw) ");
                params.put("searchLower", "%" + term.toLowerCase() + "%");
            }
            params.put("searchRaw", "%" + term + "%");
            joiner = "AND ";
        }
        if (status != null && !status.isEmpty()) {
            sb.append(joiner).append("o.status = :status ");
            params.put("status", status);
            joiner = "AND ";
        }
        if (divisionId != null) {
            sb.append(joiner).append("jd.division.lookupId = :divisionId ");
            params.put("divisionId", divisionId);
            joiner = "AND ";
        }
        if (departmentId != null) {
            sb.append(joiner).append("jd.department.lookupId = :departmentId ");
            params.put("departmentId", departmentId);
            joiner = "AND ";
        }
        if (designationId != null) {
            sb.append(joiner).append("jd.designation.lookupId = :designationId ");
            params.put("designationId", designationId);
            joiner = "AND ";
        }
        if (branchId != null) {
            sb.append(joiner).append("b.branchId = :branchId ");
            params.put("branchId", branchId);
            joiner = "AND ";
        }
        if (startDate != null) {
            sb.append(joiner).append("o.overtimeDate >= :startDate ");
            params.put("startDate", startDate);
            joiner = "AND ";
        }
        if (endDate != null) {
            sb.append(joiner).append("o.overtimeDate <= :endDate ");
            params.put("endDate", endDate);
        }
        return sb.toString();
    }

    private static Query bind(Query query, Map<String, Object> params) {
        params.forEach(query::setParameter);
        return query;
    }
}
