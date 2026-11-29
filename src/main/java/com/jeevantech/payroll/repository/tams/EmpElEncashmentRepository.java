package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpElEncashment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EmpElEncashmentRepository extends JpaRepository<EmpElEncashment, Long> {

    /** The live (non-cancelled) grant for an employee in a pay month, if any. */
    @Query("SELECT g FROM EmpElEncashment g WHERE g.employee.empNo = :empNo " +
           "AND g.payMonth = :payMonth AND g.status <> 'CANCELLED'")
    Optional<EmpElEncashment> findLive(@Param("empNo") String empNo, @Param("payMonth") String payMonth);

    @Query("SELECT g FROM EmpElEncashment g JOIN FETCH g.employee WHERE g.payMonth = :payMonth " +
           "AND g.status = :status AND g.paymentMode = 'PAYSLIP' AND g.employee.empNo IN :empNos")
    List<EmpElEncashment> findByMonthStatusAndEmployees(@Param("payMonth") String payMonth,
                                                        @Param("status") String status,
                                                        @Param("empNos") Collection<String> empNos);

    @Query("SELECT g FROM EmpElEncashment g WHERE g.employee.empNo IN :empNos AND g.status <> 'CANCELLED'")
    List<EmpElEncashment> findLiveForEmployees(@Param("empNos") Collection<String> empNos);

    /** Separate-payment grants that Payment Distribution has paid. */
    @Query("SELECT g FROM EmpElEncashment g WHERE g.paymentDistributionId IN :ids")
    List<EmpElEncashment> findByDistributionIds(@Param("ids") Collection<Long> ids);

    @Query("SELECT g FROM EmpElEncashment g WHERE g.payrollRunEntryId IN :entryIds")
    List<EmpElEncashment> findByRunEntryIds(@Param("entryIds") Collection<Long> entryIds);
}
