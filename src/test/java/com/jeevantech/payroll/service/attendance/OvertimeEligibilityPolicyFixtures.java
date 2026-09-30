package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;

import java.util.Arrays;
import java.util.Collection;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Policies for tests, with the salary categories production has. */
final class OvertimeEligibilityPolicyFixtures {

    /** The cutover production runs with. */
    static final String FROM = "2026-09-01";

    record Emp(String empNo, String category, boolean earnsOvertime) {
        static Emp staff(String empNo)   { return new Emp(empNo, "Staff", false); }
        static Emp trainee(String empNo) { return new Emp(empNo, "Trainee", false); }
        static Emp worker(String empNo)  { return new Emp(empNo, "Worker", true); }
    }

    private OvertimeEligibilityPolicyFixtures() {
    }

    /** The category rule switched off: every employee earns overtime, as before it existed. */
    static OvertimeEligibilityPolicy off() {
        return new OvertimeEligibilityPolicy(mock(MasterSalaryCategoryRepository.class), "");
    }

    /** The rule in force from 1 September 2026, for these employees. */
    static OvertimeEligibilityPolicy fromSeptember(Emp... emps) {
        return new OvertimeEligibilityPolicy(repositoryOf(emps), FROM);
    }

    static MasterSalaryCategoryRepository repositoryOf(Emp... emps) {
        MasterSalaryCategoryRepository repository = mock(MasterSalaryCategoryRepository.class);
        when(repository.findOvertimeCategories(any())).thenAnswer(inv -> {
            Collection<?> asked = inv.getArgument(0);
            return Arrays.stream(emps).filter(e -> asked.contains(e.empNo())).map(OvertimeEligibilityPolicyFixtures::row).toList();
        });
        return repository;
    }

    private static MasterSalaryCategoryRepository.OvertimeCategoryRow row(Emp e) {
        return new MasterSalaryCategoryRepository.OvertimeCategoryRow() {
            @Override public String getEmpNo()        { return e.empNo(); }
            @Override public String getCategoryName() { return e.category(); }
            @Override public Boolean getOtEligible()  { return e.earnsOvertime(); }
        };
    }
}
