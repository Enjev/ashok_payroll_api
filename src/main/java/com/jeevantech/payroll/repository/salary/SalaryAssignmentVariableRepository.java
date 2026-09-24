package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface SalaryAssignmentVariableRepository extends JpaRepository<SalaryAssignmentVariable, Long> {

    List<SalaryAssignmentVariable> findByAssignment_Id(Long assignmentId);

    List<SalaryAssignmentVariable> findByAssignment_IdIn(Collection<Long> assignmentIds);
}
