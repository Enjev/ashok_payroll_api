package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmpAttendMonthlySummaryRepository extends JpaRepository<EmpAttendMonthlySummary, Long> {

    Optional<EmpAttendMonthlySummary> findByEmployee_EmpNoAndSummaryYearAndSummaryMonth(
            String empNo, Integer year, Integer month);

    List<EmpAttendMonthlySummary> findBySummaryYearAndSummaryMonth(Integer year, Integer month);
}
