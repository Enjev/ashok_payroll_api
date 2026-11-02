package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpAttendDecideStaging;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class EmpAttendDecideStagingRepositoryCustomImpl implements EmpAttendDecideStagingRepositoryCustom {

    // The employee's fitness and benefit details are inverse one-to-ones that Hibernate cannot make
    // lazy, so they are fetched here rather than loaded one employee at a time.
    private static final String ENTITY_SELECT = "SELECT d FROM EmpAttendDecideStaging d " +
            "LEFT JOIN FETCH d.employee e " +
            "LEFT JOIN FETCH e.jobDetail j " +
            "LEFT JOIN FETCH e.fitnessDetail " +
            "LEFT JOIN FETCH e.benefitDetail " +
            "LEFT JOIN FETCH d.branch b " +
            "LEFT JOIN FETCH d.dailySummary s ";

    private static final String KEY_SELECT = "SELECT DISTINCT d.attendDate, e.empNo FROM EmpAttendDecideStaging d " +
            "JOIN d.employee e " +
            "LEFT JOIN e.jobDetail j " +
            "LEFT JOIN d.branch b ";

    @PersistenceContext
    private EntityManager em;

    @Override
    @SuppressWarnings("unchecked")
    public List<EmpAttendDecideStaging> findPendingByFilters(
            LocalDate startDate, LocalDate endDate, Integer branchId, Integer divisionId,
            Integer departmentId, Integer designationId, Integer categoryId, String search) {
        Map<String, Object> params = new HashMap<>();
        String jpql = ENTITY_SELECT
                + where("d.decision IN ('PENDING', 'EDITED') ", params, startDate, endDate, branchId, divisionId,
                        departmentId, designationId, categoryId, search)
                + "ORDER BY d.attendDate ASC, e.empNo ASC";
        return bind(em.createQuery(jpql), params).getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<EmpAttendDecideStaging> findAllByFilters(
            LocalDate startDate, LocalDate endDate, Integer branchId, Integer divisionId,
            Integer departmentId, Integer designationId, Integer categoryId, String search) {
        Map<String, Object> params = new HashMap<>();
        String jpql = ENTITY_SELECT
                + where(null, params, startDate, endDate, branchId, divisionId, departmentId, designationId,
                        categoryId, search)
                + "ORDER BY d.attendDate DESC, e.empNo ASC";
        return bind(em.createQuery(jpql), params).getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Object[]> findHistoryDayKeys(
            LocalDate startDate, LocalDate endDate, Integer branchId, Integer divisionId,
            Integer departmentId, Integer designationId, Integer categoryId, String search) {
        Map<String, Object> params = new HashMap<>();
        String jpql = KEY_SELECT
                + where(null, params, startDate, endDate, branchId, divisionId, departmentId, designationId,
                        categoryId, search)
                + "ORDER BY d.attendDate DESC, e.empNo ASC";
        return bind(em.createQuery(jpql), params).getResultList();
    }

    /** WHERE clause carrying only the filters that were supplied; a null filter adds no predicate. */
    private static String where(String firstPredicate, Map<String, Object> params,
                                LocalDate startDate, LocalDate endDate, Integer branchId, Integer divisionId,
                                Integer departmentId, Integer designationId, Integer categoryId, String search) {
        StringBuilder sb = new StringBuilder("WHERE ");
        if (firstPredicate != null) {
            sb.append(firstPredicate).append("AND ");
        }
        sb.append("d.attendDate BETWEEN :startDate AND :endDate ");
        params.put("startDate", startDate);
        params.put("endDate", endDate);
        if (branchId != null) {
            sb.append("AND b.branchId = :branchId ");
            params.put("branchId", branchId);
        }
        if (divisionId != null) {
            sb.append("AND j.division.lookupId = :divisionId ");
            params.put("divisionId", divisionId);
        }
        if (departmentId != null) {
            sb.append("AND j.department.lookupId = :departmentId ");
            params.put("departmentId", departmentId);
        }
        if (designationId != null) {
            sb.append("AND j.designation.lookupId = :designationId ");
            params.put("designationId", designationId);
        }
        if (categoryId != null) {
            sb.append("AND ((j.salaryCategory IS NOT NULL AND j.salaryCategory.id = :categoryId) " +
                    "OR (j.category IS NOT NULL AND j.category.lookupId = :categoryId)) ");
            params.put("categoryId", categoryId);
        }
        if (search != null && !search.isBlank()) {
            String pattern = "%" + search.trim().toLowerCase() + "%";
            params.put("search", pattern);
            if (search.trim().chars().allMatch(Character::isDigit)) {
                // An employee number: names never contain only digits, so skip the name columns.
                sb.append("AND LOWER(e.empNo) LIKE :search ");
            } else {
                sb.append("AND (LOWER(e.empNo) LIKE :search OR LOWER(e.empName) LIKE :search " +
                        "OR LOWER(d.empName) LIKE :search) ");
            }
        }
        return sb.toString();
    }

    private static Query bind(Query query, Map<String, Object> params) {
        params.forEach(query::setParameter);
        return query;
    }
}
