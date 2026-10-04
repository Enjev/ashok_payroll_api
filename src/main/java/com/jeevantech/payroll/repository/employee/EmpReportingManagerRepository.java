package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.dto.response.tams.ApproverInfoResponse;
import com.jeevantech.payroll.entity.employee.EmpReportingManager;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface EmpReportingManagerRepository extends JpaRepository<EmpReportingManager, Long> {
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"manager"})
    List<EmpReportingManager> findByEmpNoOrderByPriorityAsc(String empNo);
    void deleteByEmpNo(String empNo);

    /**
     * JOIN FETCH + DTO Projection:
     * Fetches all reporting managers for an employee along with their designation
     * in a SINGLE database query. Eliminates the N+1 problem where each manager
     * previously required a separate query to fetch their job details.
     */
    @Query("""
        SELECT
            rm.manager.empNo           AS managerEmpNo,
            rm.manager.empName         AS managerName,
            COALESCE(mj.designation.lookupValue, '')  AS designation
        FROM EmpReportingManager rm
        LEFT JOIN EmpJobDetail mj ON mj.employee.empNo = rm.manager.empNo
        WHERE rm.empNo = :empNo
        ORDER BY rm.priority ASC
    """)
    List<ApproverInfoResponse.Projection> findApproversForEmployee(@Param("empNo") String empNo);
}

