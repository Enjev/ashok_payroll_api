package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.request.salary.SalaryAssignmentCreateRequest;
import com.jeevantech.payroll.dto.request.salary.SalaryAssignmentVariableRequest;
import com.jeevantech.payroll.dto.response.salary.SalaryAssignmentResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.employee.EmpReportingManager;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.entity.master.MasterSalaryStructure;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import com.jeevantech.payroll.repository.master.MasterVariableRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** What the server stores for each component depends on the category's value type. */
@DisplayName("Salary assignment — amounts per category value type")
class SalaryAssignmentValueTypeTest {

    private SalaryAssignmentService service;
    private MasterSalaryCategory category;

    @BeforeEach
    void setUp() {
        EmpSalaryAssignmentRepository assignments = mock(EmpSalaryAssignmentRepository.class);
        EmpMasterRepository employees = mock(EmpMasterRepository.class);
        MasterSalaryCategoryRepository categories = mock(MasterSalaryCategoryRepository.class);
        MasterVariableRepository variables = mock(MasterVariableRepository.class);
        service = new SalaryAssignmentService(
                mock(com.jeevantech.payroll.service.process.PayrollPrerequisiteGuard.class), assignments, employees, categories, variables,
                mock(EmpJobDetailRepository.class), mock(EntityManager.class));

        EmpJobDetail job = new EmpJobDetail();
        job.setReportingManagers(List.of(new EmpReportingManager()));
        EmpMaster emp = new EmpMaster();
        emp.setEmpNo("E1");
        emp.setJobDetail(job);
        when(employees.findById("E1")).thenReturn(Optional.of(emp));

        category = MasterSalaryCategory.builder().id(7).categoryName("Staff")
                .salaryStructures(new java.util.ArrayList<>()).build();
        when(categories.findById(7)).thenReturn(Optional.of(category));

        when(assignments.findByEmployee_EmpNoOrderByEffectiveDateDesc(anyString())).thenReturn(List.of());
        when(assignments.save(any())).thenAnswer(i -> i.getArgument(0));
        when(variables.findById(anyInt())).thenAnswer(i -> Optional.of(variable(i.getArgument(0))));
        when(variables.getReferenceById(anyInt())).thenAnswer(i -> variable(i.getArgument(0)));
    }

    private MasterVariable variable(int id) {
        MasterVariable v = new MasterVariable();
        v.setId(id);
        v.setVariableName("Var" + id);
        return v;
    }

    private void structure(int variableId, String value, String type) {
        category.getSalaryStructures().add(MasterSalaryStructure.builder().salaryCategory(category)
                .variable(variable(variableId)).value(new BigDecimal(value)).valueType(type).build());
    }

    private SalaryAssignmentResponse create(String clientAmount) {
        return service.create(SalaryAssignmentCreateRequest.builder().empNo("E1").categoryId(7)
                .basicSalary(new BigDecimal("20000"))
                .variableAssignments(List.of(SalaryAssignmentVariableRequest.builder().variableId(1)
                        .variableName("Var1").calculatedAmount(new BigDecimal(clientAmount)).build()))
                .build());
    }

    private BigDecimal storedAmount(SalaryAssignmentResponse r) {
        return r.getVariables().get(0).getAmount();
    }

    @Test
    @DisplayName("a PERCENTAGE component is a share of basic: 40% of 20,000 is 8,000")
    void percentage() {
        structure(1, "40", "PERCENTAGE");
        assertThat(storedAmount(create("1"))).isEqualByComparingTo("8000");
    }

    @Test
    @DisplayName("a FIXED component is stored as that rupee amount")
    void fixed() {
        structure(1, "1500", "FIXED");
        assertThat(storedAmount(create("1"))).isEqualByComparingTo("1500");
    }

    @Test
    @DisplayName("a legacy component with no type keeps the amount the client sent")
    void legacyKeepsClientAmount() {
        structure(1, "40", null);
        assertThat(storedAmount(create("8000"))).isEqualByComparingTo("8000");
    }
}
