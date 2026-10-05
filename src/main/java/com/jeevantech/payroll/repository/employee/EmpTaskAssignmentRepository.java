package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpTaskAssignment;
import com.jeevantech.payroll.entity.employee.EmpTaskAssignmentMember;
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
     * Employee numbers currently active in a task team on the date. A person who has been released
     * is free again, so only open stints count. {@code excludeId} lets an edit ignore its own team
     * (pass -1 when creating).
     */
    @Query("SELECT m.empNo FROM EmpTaskAssignment a JOIN a.members m " +
           "WHERE a.assignmentDate = :date AND a.id <> :excludeId AND m.leftAt IS NULL AND m.empNo IN :empNos")
    List<String> findAssignedEmpNos(@Param("date") LocalDate date,
                                    @Param("excludeId") Long excludeId,
                                    @Param("empNos") Collection<String> empNos);

    /** Every employee number active in a task team on the date (used to keep them off the machine list). */
    @Query("SELECT m.empNo FROM EmpTaskAssignment a JOIN a.members m WHERE a.assignmentDate = :date AND m.leftAt IS NULL")
    List<String> findAllAssignedEmpNos(@Param("date") LocalDate date);

    /** All stints (open and finished, on any team) of the given people on the date: for overlap and shift-cap checks. */
    @Query("SELECT m FROM EmpTaskAssignment a JOIN a.members m " +
           "WHERE a.assignmentDate = :date AND m.empNo IN :empNos")
    List<EmpTaskAssignmentMember> findStintsOnDate(@Param("date") LocalDate date,
                                                   @Param("empNos") Collection<String> empNos);

    /**
     * Same stints with the start time of the task each belongs to (row = [member, task start]): a
     * time earlier than that start is on the next day, so overlap checks need it.
     */
    @Query("SELECT m, a.startTime FROM EmpTaskAssignment a JOIN a.members m " +
           "WHERE a.assignmentDate = :date AND m.empNo IN :empNos")
    List<Object[]> findStintsWithTaskStart(@Param("date") LocalDate date,
                                           @Param("empNos") Collection<String> empNos);

    /**
     * Takes a transaction-scoped advisory lock on {@code key}, waiting if another transaction holds it.
     * It is released at commit or rollback. Used to serialise "is this person free?" checks with the
     * insert that follows, so two requests cannot both put the same person on a task.
     */
    @Query(value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtext(:key))) AS locked", nativeQuery = true)
    Integer lockKey(@Param("key") String key);

    /** Completed teams in a date window — the ones that have ratings and worked hours. */
    @Query("SELECT a FROM EmpTaskAssignment a WHERE a.assignmentDate BETWEEN :from AND :to AND a.status = 'COMPLETED'")
    List<EmpTaskAssignment> findCompletedBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
