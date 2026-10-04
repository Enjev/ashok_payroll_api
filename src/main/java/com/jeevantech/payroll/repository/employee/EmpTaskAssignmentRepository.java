package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpTaskAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

@Repository
public interface EmpTaskAssignmentRepository extends JpaRepository<EmpTaskAssignment, Long> {

    List<EmpTaskAssignment> findByAssignmentDateOrderByIdDesc(LocalDate date);

    List<EmpTaskAssignment> findByAssignmentDateBetween(LocalDate from, LocalDate to);

    /**
     * Employee numbers already in a task team on the date. {@code excludeId} lets an edit ignore its
     * own team (pass -1 when creating).
     */
    @Query("SELECT m.empNo FROM EmpTaskAssignment a JOIN a.members m " +
           "WHERE a.assignmentDate = :date AND a.id <> :excludeId AND m.empNo IN :empNos")
    List<String> findAssignedEmpNos(@Param("date") LocalDate date,
                                    @Param("excludeId") Long excludeId,
                                    @Param("empNos") Collection<String> empNos);

    /** Every employee number in a task team on the date (used to keep them off the machine list). */
    @Query("SELECT m.empNo FROM EmpTaskAssignment a JOIN a.members m WHERE a.assignmentDate = :date")
    List<String> findAllAssignedEmpNos(@Param("date") LocalDate date);

    /** Completed teams in a date window — the ones that have ratings and worked hours. */
    @Query("SELECT a FROM EmpTaskAssignment a WHERE a.assignmentDate BETWEEN :from AND :to AND a.status = 'COMPLETED'")
    List<EmpTaskAssignment> findCompletedBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
