package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendMonthlySummaryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MonthlyAttendanceConsolidationService {

    private final EmpAttendDailySummaryRepository dailySummaryRepository;
    private final EmpAttendMonthlySummaryRepository monthlySummaryRepository;
    private final EmpMasterRepository empMasterRepository;
    private final ApplicationContext applicationContext;

    @Transactional
    public EmpAttendMonthlySummary consolidateForEmployee(String empNo, int year, int month) {
        EmpMaster employee = empMasterRepository.findByEmpNoWithJobDetail(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", empNo));
        EmpJobDetail job = employee.getJobDetail();
        if (job == null || job.getBranch() == null) {
            throw new com.jeevantech.payroll.exception.ValidationException("Employee has no job detail or branch");
        }
        MasterBranch branch = job.getBranch();

        List<EmpAttendDailySummary> rows = dailySummaryRepository.findByEmployeeAndMonth(empNo, year, month);

        int daysInMonth = YearMonth.of(year, month).lengthOfMonth();

        BigDecimal present = BigDecimal.ZERO;
        BigDecimal absent = BigDecimal.ZERO;
        BigDecimal leave = BigDecimal.ZERO;
        int holidays = 0;
        int weekOffs = 0;
        BigDecimal onDuty = BigDecimal.ZERO;
        int halfDayCount = 0;
        BigDecimal totalHours = BigDecimal.ZERO;
        BigDecimal lop = BigDecimal.ZERO;

        for (EmpAttendDailySummary s : rows) {
            String st = s.getStatus() != null ? s.getStatus() : "ABSENT";
            if (s.getTotalWorkHours() != null) {
                totalHours = totalHours.add(s.getTotalWorkHours());
            }
            switch (st) {
                case "PRESENT" -> present = present.add(BigDecimal.ONE);
                case "ON_DUTY" -> {
                    present = present.add(BigDecimal.ONE);
                    onDuty = onDuty.add(BigDecimal.ONE);
                }
                case "ABSENT" -> {
                    absent = absent.add(BigDecimal.ONE);
                    lop = lop.add(BigDecimal.ONE);
                }
                case "ANOMALY" -> {
                    // Missing IN or OUT punch — treated as absent for LOP purposes.
                    // HR must resolve this record via requiresAction workflow.
                    absent = absent.add(BigDecimal.ONE);
                    lop = lop.add(BigDecimal.ONE);
                }
                case "LEAVE" -> leave = leave.add(BigDecimal.ONE);
                case "HOLIDAY" -> holidays++;
                case "WEEK_OFF" -> weekOffs++;
                case "HALF_DAY" -> {
                    halfDayCount++;
                    present = present.add(new BigDecimal("0.5"));
                    absent = absent.add(new BigDecimal("0.5"));
                    lop = lop.add(new BigDecimal("0.5"));
                }
                case "HALF_DAY_LEAVE" -> {
                    halfDayCount++;
                    leave = leave.add(new BigDecimal("0.5"));
                    present = present.add(new BigDecimal("0.5"));
                }
                case "HALF_DAY_ON_DUTY" -> {
                    halfDayCount++;
                    present = present.add(new BigDecimal("0.5"));
                    onDuty = onDuty.add(new BigDecimal("0.5"));
                }
                case "HALF_DAY_PERMISSION" -> {
                    // Half-day with approved permission: employee present 0.5 days,
                    // permission covers the other 0.5 — no LOP applied.
                    halfDayCount++;
                    present = present.add(new BigDecimal("0.5"));
                    absent = absent.add(new BigDecimal("0.5"));
                    lop = lop.add(new BigDecimal("0.5"));
                }
                default -> {
                    // ignore unknown statuses
                }
            }
        }

        int totalWorkingDays = daysInMonth - holidays - weekOffs;
        if (totalWorkingDays < 0) {
            totalWorkingDays = 0;
        }

        EmpAttendMonthlySummary entity = monthlySummaryRepository
                .findByEmployee_EmpNoAndSummaryYearAndSummaryMonth(empNo, year, month)
                .orElseGet(() -> EmpAttendMonthlySummary.builder()
                        .employee(employee)
                        .branch(branch)
                        .summaryYear(year)
                        .summaryMonth(month)
                        .build());

        entity.setBranch(branch);
        entity.setTotalWorkingDays(totalWorkingDays);
        entity.setPresentDays(present.setScale(2, RoundingMode.HALF_UP));
        entity.setAbsentDays(absent.setScale(2, RoundingMode.HALF_UP));
        entity.setLeaveDays(leave.setScale(2, RoundingMode.HALF_UP));
        entity.setHolidayDays(holidays);
        entity.setWeekOffDays(weekOffs);
        entity.setOnDutyDays(onDuty.setScale(2, RoundingMode.HALF_UP));
        entity.setHalfDayCount(halfDayCount);
        entity.setTotalWorkHours(totalHours.setScale(2, RoundingMode.HALF_UP));
        entity.setLopDays(lop.setScale(2, RoundingMode.HALF_UP));
        if (entity.getStatus() == null) {
            entity.setStatus("DRAFT");
        }

        return monthlySummaryRepository.save(entity);
    }

    @Transactional
    public int consolidateAllActiveForMonth(int year, int month) {
        int success = 0;
        int failed = 0;
        int page = 0;
        int size = 200;
        Page<EmpMaster> empPage;
        
        MonthlyAttendanceConsolidationService proxy = applicationContext.getBean(MonthlyAttendanceConsolidationService.class);

        do {
            empPage = empMasterRepository.findByStatus("ACTIVE", PageRequest.of(page, size));
            for (EmpMaster e : empPage.getContent()) {
                try {
                    proxy.consolidateForEmployee(e.getEmpNo(), year, month);
                    success++;
                } catch (Exception ex) {
                    failed++;
                    org.slf4j.LoggerFactory.getLogger(MonthlyAttendanceConsolidationService.class)
                            .warn("Skipped consolidation for emp [{}] for {}-{}: {}",
                                    e.getEmpNo(), year, month, ex.getMessage());
                }
            }
            page++;
        } while (empPage.hasNext());

        if (failed > 0) {
            org.slf4j.LoggerFactory.getLogger(MonthlyAttendanceConsolidationService.class)
                    .warn("Monthly consolidation for {}-{} completed with {} success, {} skipped",
                            year, month, success, failed);
        }
        return success;
    }

    @Transactional(readOnly = true)
    public EmpAttendMonthlySummary getMonthlySummary(String empNo, int year, int month) {
        return monthlySummaryRepository.findByEmployee_EmpNoAndSummaryYearAndSummaryMonth(empNo, year, month)
                .orElseThrow(() -> new ResourceNotFoundException("MonthlyAttendance", "empNo-year-month",
                        empNo + "-" + year + "-" + month));
    }

    @Transactional
    public EmpAttendMonthlySummary finalizeMonthlySummary(Long monthlySummaryId) {
        EmpAttendMonthlySummary m = monthlySummaryRepository.findById(monthlySummaryId)
                .orElseThrow(() -> new ResourceNotFoundException("MonthlyAttendance", "id", monthlySummaryId));
        m.setStatus("FINALIZED");
        return monthlySummaryRepository.save(m);
    }
}
