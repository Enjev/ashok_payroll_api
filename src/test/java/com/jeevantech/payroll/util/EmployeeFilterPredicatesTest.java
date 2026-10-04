package com.jeevantech.payroll.util;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class EmployeeFilterPredicatesTest {

    @Test
    void blankOrMissingGenderMeansNoFilter() {
        assertNull(EmployeeFilterPredicates.normalizeGender(null));
        assertNull(EmployeeFilterPredicates.normalizeGender(""));
        assertNull(EmployeeFilterPredicates.normalizeGender("   "));
    }

    @Test
    void genderIsTrimmedAndLowerCased() {
        assertEquals("female", EmployeeFilterPredicates.normalizeGender("  Female "));
    }

    @Test
    void nothingIsAddedWhenFiltersAreAbsent() {
        CriteriaBuilder cb = mock(CriteriaBuilder.class);
        List<Predicate> predicates = new ArrayList<>();

        EmployeeFilterPredicates.addGender(predicates, cb, null, null);
        EmployeeFilterPredicates.addAccommodation(predicates, cb, null, null);

        assertTrue(predicates.isEmpty());
        verifyNoInteractions(cb);
    }
}
