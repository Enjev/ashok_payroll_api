package com.jeevantech.payroll.util;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;

import java.util.List;
import java.util.Locale;

/**
 * Shared, null-safe gender / accommodation predicates for Specification-based list endpoints.
 *
 * <p>Both filters are optional: a missing (null / blank) value adds no predicate at all, so callers
 * stay backwards compatible. They are applied in the database query, never in memory. Gender is
 * matched case-insensitively against {@code emp_master.gender} (the screens send the lookup value,
 * e.g. "Male"); accommodation is the {@code lookupId} of the job detail's accommodation.</p>
 */
public final class EmployeeFilterPredicates {

    private EmployeeFilterPredicates() {
    }

    /** Lower-cased trimmed gender, or null when there is nothing to filter on. */
    public static String normalizeGender(String gender) {
        if (gender == null || gender.isBlank()) {
            return null;
        }
        return gender.trim().toLowerCase(Locale.ROOT);
    }

    /** Adds {@code lower(employee.gender) = :gender} when a gender was supplied. */
    public static void addGender(List<Predicate> predicates, CriteriaBuilder cb,
                                 Path<?> employee, String gender) {
        String g = normalizeGender(gender);
        if (g != null) {
            predicates.add(cb.equal(cb.lower(employee.<String>get("gender")), g));
        }
    }

    /** Adds {@code jobDetail.accommodation.lookupId = :id} when an accommodation was supplied. */
    public static void addAccommodation(List<Predicate> predicates, CriteriaBuilder cb,
                                        From<?, ?> jobDetail, Integer accommodationId) {
        if (accommodationId != null) {
            predicates.add(cb.equal(
                    jobDetail.join("accommodation", JoinType.LEFT).get("lookupId"), accommodationId));
        }
    }
}
