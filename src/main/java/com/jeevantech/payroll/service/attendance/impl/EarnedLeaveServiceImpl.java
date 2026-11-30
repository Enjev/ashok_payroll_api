package com.jeevantech.payroll.service.attendance.impl;

import com.jeevantech.payroll.dto.request.leave.EarnedLeaveFilterRequest;
import com.jeevantech.payroll.dto.request.leave.ElGrantRequest;
import com.jeevantech.payroll.dto.request.leave.ElOpeningRequest;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.leave.ElLedgerRowResponse;
import com.jeevantech.payroll.dto.response.leave.ElOpeningImportResult;
import com.jeevantech.payroll.dto.response.leave.ElSummaryResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.tams.EmpElEncashment;
import com.jeevantech.payroll.entity.tams.EmpElLedger;
import com.jeevantech.payroll.entity.tams.EmpElOpening;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunRepository;
import com.jeevantech.payroll.repository.tams.EmpElEncashmentRepository;
import com.jeevantech.payroll.repository.tams.EmpElLedgerRepository;
import com.jeevantech.payroll.repository.tams.EmpElOpeningRepository;
import com.jeevantech.payroll.service.attendance.EarnedLeaveService;
import com.jeevantech.payroll.service.attendance.ElLedgerService;
import com.jeevantech.payroll.util.EmployeeFilterPredicates;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class EarnedLeaveServiceImpl implements EarnedLeaveService {

    private static final BigDecimal ELIGIBILITY = BigDecimal.valueOf(ElLedgerService.ELIGIBILITY_DAYS);

    private final EmpMasterRepository empMasterRepository;
    private final EmpElOpeningRepository openingRepository;
    private final EmpElLedgerRepository ledgerRepository;
    private final EmpElEncashmentRepository encashmentRepository;
    private final EmpSalaryAssignmentRepository salaryAssignmentRepository;
    private final PayrollRunRepository payrollRunRepository;
    private final ElLedgerService elLedgerService;
    private final TransactionTemplate tx;
    private final com.jeevantech.payroll.service.process.PayrollPrerequisiteGuard prerequisiteGuard;

    // ══════════════════════════════════════════════════════════════════════
    //  LIST
    // ══════════════════════════════════════════════════════════════════════

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<ElSummaryResponse> getPagedEarnedLeaves(EarnedLeaveFilterRequest request) {
        String payMonth = request.getPayMonth() != null ? request.getPayMonth() : YearMonth.now().toString();

        Specification<EmpMaster> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("status"), "ACTIVE"));

            if (request.getSearchTerm() != null && !request.getSearchTerm().isBlank()) {
                String term = "%" + request.getSearchTerm().trim().toLowerCase() + "%";
                predicates.add(cb.or(cb.like(cb.lower(root.get("empNo")), term),
                        cb.like(cb.lower(root.get("empName")), term)));
            }
            EmployeeFilterPredicates.addGender(predicates, cb, root, request.getGender());

            Integer catFilterId = request.getEffectiveCategoryId();
            if (request.getBranchId() != null || request.getDivisionId() != null
                    || request.getDepartmentId() != null || request.getDesignationId() != null
                    || request.getAccommodationId() != null || catFilterId != null) {
                Join<EmpMaster, EmpJobDetail> jobJoin = root.join("jobDetail", JoinType.LEFT);
                EmployeeFilterPredicates.addAccommodation(predicates, cb, jobJoin, request.getAccommodationId());
                if (request.getBranchId() != null) {
                    predicates.add(cb.equal(jobJoin.join("branch", JoinType.LEFT).get("branchId"), request.getBranchId()));
                }
                if (request.getDivisionId() != null) {
                    predicates.add(cb.equal(jobJoin.join("division", JoinType.LEFT).get("lookupId"), request.getDivisionId()));
                }
                if (request.getDepartmentId() != null) {
                    predicates.add(cb.equal(jobJoin.join("department", JoinType.LEFT).get("lookupId"), request.getDepartmentId()));
                }
                if (request.getDesignationId() != null) {
                    predicates.add(cb.equal(jobJoin.join("designation", JoinType.LEFT).get("lookupId"), request.getDesignationId()));
                }
                if (catFilterId != null) {
                    Subquery<String> saSubquery = query.subquery(String.class);
                    Root<EmpSalaryAssignment> saRoot = saSubquery.from(EmpSalaryAssignment.class);
                    saSubquery.select(saRoot.get("employee").get("empNo")).where(
                            cb.equal(saRoot.get("salaryCategory").get("id"), catFilterId),
                            cb.equal(saRoot.get("status"), "ACTIVE"),
                            cb.isNull(saRoot.get("effectiveTo")));
                    predicates.add(cb.or(
                            cb.equal(jobJoin.join("salaryCategory", JoinType.LEFT).get("id"), catFilterId),
                            root.get("empNo").in(saSubquery)));
                }
            }

            // Eligibility only ever moves one way, so "some ledger row is eligible, or the imported
            // opening already was" is exactly "has reached 240 days".
            String elig = request.getEligibilityStatus();
            if ("ELIGIBLE".equalsIgnoreCase(elig) || "INELIGIBLE".equalsIgnoreCase(elig)) {
                Subquery<Long> led = query.subquery(Long.class);
                Root<EmpElLedger> lr = led.from(EmpElLedger.class);
                led.select(lr.get("id")).where(cb.equal(lr.get("employee"), root), cb.isTrue(lr.get("isEligible")));
                Subquery<Long> op = query.subquery(Long.class);
                Root<EmpElOpening> or = op.from(EmpElOpening.class);
                op.select(or.get("id")).where(cb.equal(or.get("employee"), root),
                        cb.greaterThanOrEqualTo(or.get("openingWorkedDays"), ELIGIBILITY));
                Predicate eligible = cb.or(cb.exists(led), cb.exists(op));
                predicates.add("ELIGIBLE".equalsIgnoreCase(elig) ? eligible : cb.not(eligible));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<EmpMaster> page = empMasterRepository.findAll(spec, PageRequest.of(
                Math.max(0, request.getPage()),
                request.getSize() > 0 ? request.getSize() : 10,
                Sort.by(Sort.Direction.ASC, "empNo")));

        List<ElSummaryResponse> content = summarize(page.getContent(), payMonth);
        return PagedResponse.<ElSummaryResponse>builder()
                .content(content)
                .page(page.getNumber())
                .size(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .first(page.isFirst())
                .last(page.isLast())
                .hasNext(page.hasNext())
                .hasPrevious(page.hasPrevious())
                .build();
    }

    /** Builds summaries for a batch of employees with a fixed number of queries. */
    private List<ElSummaryResponse> summarize(List<EmpMaster> employees, String payMonth) {
        if (employees.isEmpty()) return List.of();
        List<String> empNos = employees.stream().map(EmpMaster::getEmpNo).toList();

        Map<String, EmpElOpening> openings = openingRepository.findByEmployee_EmpNoIn(empNos).stream()
                .collect(Collectors.toMap(o -> o.getEmployee().getEmpNo(), o -> o));
        Map<String, EmpElLedger> latest = new HashMap<>();
        for (EmpElLedger l : ledgerRepository.findAllForEmployees(empNos)) {
            latest.put(l.getEmployee().getEmpNo(), l);   // rows arrive oldest first, so the last one wins
        }
        Map<String, EmpElEncashment> grants = encashmentRepository.findLiveForEmployees(empNos).stream()
                .filter(g -> g.getPayMonth().equals(payMonth))
                .collect(Collectors.toMap(g -> g.getEmployee().getEmpNo(), g -> g, (a, b) -> a));
        Map<String, EmpSalaryAssignment> salary = salaryAssignmentRepository
                .findByEmployee_EmpNoInAndStatusAndEffectiveToIsNull(empNos, "ACTIVE").stream()
                .filter(s -> s.getEmployee() != null)
                .collect(Collectors.toMap(s -> s.getEmployee().getEmpNo(), s -> s, (a, b) -> a));

        return employees.stream()
                .map(e -> toSummary(e, openings.get(e.getEmpNo()), latest.get(e.getEmpNo()),
                        grants.get(e.getEmpNo()), salary.get(e.getEmpNo())))
                .collect(Collectors.toList());
    }

    private ElSummaryResponse toSummary(EmpMaster emp, EmpElOpening opening, EmpElLedger latest,
                                        EmpElEncashment grant, EmpSalaryAssignment assignment) {
        EmpJobDetail job = emp.getJobDetail();
        String category = "-";
        if (job != null) {
            if (job.getSalaryCategory() != null) category = job.getSalaryCategory().getCategoryName();
            else if (job.getCategory() != null) category = job.getCategory().getLookupValue();
        }

        BigDecimal cum;
        BigDecimal remaining;
        BigDecimal balance;
        boolean eligible;
        if (latest != null) {
            cum = latest.getClosingCumWorkedDays();
            remaining = latest.getClosingRemainingDays();
            balance = latest.getClosingBalance();
            eligible = Boolean.TRUE.equals(latest.getIsEligible());
        } else if (opening != null) {
            cum = opening.getOpeningWorkedDays();
            remaining = opening.getOpeningRemainingDays();
            balance = opening.getOpeningElBalance();
            eligible = cum.compareTo(ELIGIBILITY) >= 0;
        } else {
            cum = BigDecimal.ZERO;
            remaining = BigDecimal.ZERO;
            balance = BigDecimal.ZERO;
            eligible = false;
        }

        return ElSummaryResponse.builder()
                .empNo(emp.getEmpNo())
                .empName(emp.getEmpName())
                .department(job != null && job.getDepartment() != null ? job.getDepartment().getLookupValue() : "-")
                .designation(job != null && job.getDesignation() != null ? job.getDesignation().getLookupValue() : "-")
                .branch(job != null && job.getBranch() != null ? job.getBranch().getBranchName() : "-")
                .category(category)
                .dateOfJoining(job != null ? job.getDateOfJoining() : null)
                .openingAsOfMonth(opening != null ? opening.getAsOfMonth() : null)
                .openingWorkedDays(opening != null ? opening.getOpeningWorkedDays() : null)
                .openingRemainingDays(opening != null ? opening.getOpeningRemainingDays() : null)
                .openingElBalance(opening != null ? opening.getOpeningElBalance() : null)
                .openingMissing(opening == null)
                .latestLedgerMonth(latest != null ? ElLedgerService.payMonth(latest.getLedgerYear(), latest.getLedgerMonth()) : null)
                .cumWorkedDays(cum)
                .remainingDays(remaining)
                .elBalance(balance)
                .eligible(eligible)
                .daysToEligible(eligible ? BigDecimal.ZERO : ELIGIBILITY.subtract(cum))
                .salaryRate(calculateSalaryRate(emp, assignment))
                .grantId(grant != null ? grant.getId() : null)
                .grantPayMonth(grant != null ? grant.getPayMonth() : null)
                .grantDays(grant != null ? grant.getDays() : null)
                .grantAmount(grant != null ? grant.getAmount() : null)
                .grantStatus(grant != null ? grant.getStatus() : null)
                .grantPaymentMode(grant != null ? grant.getPaymentMode() : null)
                .build();
    }

    // ══════════════════════════════════════════════════════════════════════
    //  LEDGER (per employee)
    // ══════════════════════════════════════════════════════════════════════

    @Override
    @Transactional(readOnly = true)
    public ElLedgerRowResponse.History getLedger(String empNo, Integer year) {
        EmpMaster emp = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found with id: " + empNo));
        int y = year != null ? year : LocalDate.now().getYear();

        List<ElLedgerRowResponse> months = ledgerRepository.findForEmployeeAndYear(empNo, y).stream()
                .map(l -> ElLedgerRowResponse.builder()
                        .year(l.getLedgerYear())
                        .month(l.getLedgerMonth())
                        .monthName(Month.of(l.getLedgerMonth()).name().substring(0, 3))
                        .openingCumWorkedDays(l.getOpeningCumWorkedDays())
                        .monthWorkedDays(l.getMonthWorkedDays())
                        .closingCumWorkedDays(l.getClosingCumWorkedDays())
                        .openingRemainingDays(l.getOpeningRemainingDays())
                        .earnedElDays(l.getEarnedElDays())
                        .closingRemainingDays(l.getClosingRemainingDays())
                        .openingBalance(l.getOpeningBalance())
                        .encashedDays(l.getEncashedDays())
                        .closingBalance(l.getClosingBalance())
                        .eligible(Boolean.TRUE.equals(l.getIsEligible()))
                        .becameEligible(Boolean.TRUE.equals(l.getBecameEligible()))
                        .build())
                .toList();

        return ElLedgerRowResponse.History.builder()
                .summary(summarize(List.of(emp), YearMonth.now().toString()).get(0))
                .months(months)
                .build();
    }

    // ══════════════════════════════════════════════════════════════════════
    //  OPENING VALUES
    // ══════════════════════════════════════════════════════════════════════

    @Override
    @Transactional
    public ElSummaryResponse saveOpening(String empNo, ElOpeningRequest request) {
        EmpMaster emp = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found with id: " + empNo));
        validateOpening(request.getAsOfMonth(), request.getOpeningRemainingDays());

        // A later cut-over than months already calculated here would orphan those months.
        int asOfIdx = ElLedgerService.monthIndex(request.getAsOfMonth());
        boolean conflicts = ledgerRepository.findAllForEmployee(empNo).stream().anyMatch(l -> l.monthIndex() <= asOfIdx);
        if (conflicts) {
            throw new ValidationException("EL has already been calculated for " + request.getAsOfMonth()
                    + " or earlier. Revert those attendance months before moving the opening to this date.");
        }

        EmpElOpening opening = openingRepository.findByEmployee_EmpNo(empNo)
                .orElseGet(() -> EmpElOpening.builder().employee(emp).build());
        opening.setAsOfMonth(request.getAsOfMonth());
        opening.setOpeningWorkedDays(request.getOpeningWorkedDays());
        opening.setOpeningRemainingDays(request.getOpeningRemainingDays());
        opening.setOpeningElBalance(request.getOpeningElBalance());
        opening.setRemarks(request.getRemarks());
        openingRepository.save(opening);

        // Later months were built on the old opening; re-walk them. Throws (rolling this back) if a
        // lower balance would leave a grant uncovered.
        elLedgerService.rebuild(empNo);
        return summarize(List.of(emp), YearMonth.now().toString()).get(0);
    }

    @Override
    public ElOpeningImportResult importOpening(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new ValidationException("Upload an Excel file.");

        List<String> errors = new ArrayList<>();
        record Parsed(int rowNo, String empNo, String asOf, BigDecimal worked, BigDecimal remaining, BigDecimal balance) { }
        List<Parsed> parsed = new ArrayList<>();

        try (InputStream in = file.getInputStream(); Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheetAt(0);
            DataFormatter fmt = new DataFormatter();
            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                String empNo = fmt.formatCellValue(row.getCell(0)).trim();
                if (empNo.isEmpty()) continue;
                int rowNo = r + 1;
                try {
                    parsed.add(new Parsed(rowNo, empNo, readMonth(row.getCell(1), fmt),
                            readDecimal(row.getCell(2), fmt, "OpeningWorkedDays"),
                            readDecimal(row.getCell(3), fmt, "RemainingDays"),
                            readDecimal(row.getCell(4), fmt, "OpeningELBalance")));
                } catch (ValidationException e) {
                    errors.add("Row " + rowNo + " (" + empNo + "): " + e.getMessage());
                }
            }
        } catch (IOException | RuntimeException e) {
            if (e instanceof ValidationException) throw (ValidationException) e;
            throw new ValidationException("Could not read the Excel file: " + e.getMessage());
        }

        List<String> empNos = parsed.stream().map(Parsed::empNo).distinct().toList();
        Map<String, EmpMaster> employees = empMasterRepository.findAllById(empNos).stream()
                .collect(Collectors.toMap(EmpMaster::getEmpNo, e -> e));
        // Earliest month already calculated here, per employee. Openings may still be imported for
        // them (e.g. after a backfill) as long as the cut-over is before that month.
        Map<String, Integer> firstLedgerMonth = new HashMap<>();
        for (EmpElLedger l : ledgerRepository.findAllForEmployees(empNos)) {
            firstLedgerMonth.merge(l.getEmployee().getEmpNo(), l.monthIndex(), Math::min);
        }
        Map<String, EmpElOpening> existing = openingRepository.findByEmployee_EmpNoIn(empNos).stream()
                .collect(Collectors.toMap(o -> o.getEmployee().getEmpNo(), o -> o));

        List<EmpElOpening> toSave = new ArrayList<>();          // no ledger yet: one batch
        List<EmpElOpening> toSaveAndRebuild = new ArrayList<>(); // ledger exists: chain must be re-walked
        Set<String> seen = new HashSet<>();
        for (Parsed p : parsed) {
            String who = "Row " + p.rowNo() + " (" + p.empNo() + "): ";
            if (!employees.containsKey(p.empNo())) { errors.add(who + "unknown employee"); continue; }
            if (!seen.add(p.empNo())) { errors.add(who + "employee appears more than once in the file"); continue; }
            try {
                validateOpening(p.asOf(), p.remaining());
            } catch (ValidationException e) { errors.add(who + e.getMessage()); continue; }

            Integer firstIdx = firstLedgerMonth.get(p.empNo());
            if (firstIdx != null && ElLedgerService.monthIndex(p.asOf()) >= firstIdx) {
                errors.add(who + "EL is already calculated from " + ElLedgerService.payMonthOf(firstIdx)
                        + "; the opening must be as of an earlier month, or those months reverted first");
                continue;
            }

            EmpElOpening o = existing.getOrDefault(p.empNo(),
                    EmpElOpening.builder().employee(employees.get(p.empNo())).build());
            o.setAsOfMonth(p.asOf());
            o.setOpeningWorkedDays(p.worked());
            o.setOpeningRemainingDays(p.remaining());
            o.setOpeningElBalance(p.balance());
            o.setRemarks("Imported from old system");
            (firstIdx == null ? toSave : toSaveAndRebuild).add(o);
        }

        int imported = 0;
        if (!toSave.isEmpty()) {
            tx.executeWithoutResult(s -> openingRepository.saveAll(toSave));
            imported += toSave.size();
        }
        // One transaction each: re-walking the chain can fail (a grant no longer covered), and that
        // must reject only that employee.
        for (EmpElOpening o : toSaveAndRebuild) {
            String empNo = o.getEmployee().getEmpNo();
            try {
                tx.executeWithoutResult(s -> {
                    openingRepository.save(o);
                    elLedgerService.rebuild(empNo);
                });
                imported++;
            } catch (ValidationException e) {
                errors.add(empNo + ": " + e.getMessage());
            }
        }
        log.info("EL opening import: {} imported, {} rejected", imported, errors.size());
        return ElOpeningImportResult.builder().imported(imported).failed(errors.size()).errors(errors).build();
    }

    @Override
    public ElLedgerService.BackfillResult backfill(String fromMonth, String toMonth) {
        try {
            return elLedgerService.backfill(YearMonth.parse(fromMonth), YearMonth.parse(toMonth));
        } catch (java.time.format.DateTimeParseException | NullPointerException e) {
            throw new ValidationException("Months must look like 2026-09.");
        }
    }

    @Override
    public byte[] openingTemplate() {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("EL Opening");
            Row header = sheet.createRow(0);
            String[] cols = {"EmpNo", "AsOfMonth", "OpeningWorkedDays", "RemainingDays", "OpeningELBalance"};
            for (int i = 0; i < cols.length; i++) {
                header.createCell(i).setCellValue(cols[i]);
                sheet.setColumnWidth(i, 22 * 256);
            }
            // AsOfMonth is text: Excel would otherwise turn "2026-08" into a date.
            CellStyle text = wb.createCellStyle();
            text.setDataFormat(wb.createDataFormat().getFormat("@"));
            sheet.setDefaultColumnStyle(1, text);
            Row sample = sheet.createRow(1);
            sample.createCell(0).setCellValue("10063");
            sample.createCell(1).setCellValue("2026-08");
            sample.getCell(1).setCellStyle(text);
            sample.createCell(2).setCellValue(300);
            sample.createCell(3).setCellValue(5);
            sample.createCell(4).setCellValue(15);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not build the template", e);
        }
    }

    private static void validateOpening(String asOfMonth, BigDecimal remaining) {
        ElLedgerService.monthIndex(asOfMonth);   // format check
        if (remaining.compareTo(ElLedgerService.EL_FACTOR) >= 0) {
            throw new ValidationException("Remaining days must be below 20; a full 20 is already an EL day.");
        }
    }

    private static String readMonth(Cell cell, DataFormatter fmt) {
        if (cell == null) throw new ValidationException("AsOfMonth is empty");
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            LocalDate d = cell.getDateCellValue().toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            return YearMonth.from(d).toString();
        }
        String v = fmt.formatCellValue(cell).trim();
        if (!v.matches("\\d{4}-(0[1-9]|1[0-2])")) {
            throw new ValidationException("AsOfMonth '" + v + "' must look like 2026-08");
        }
        return v;
    }

    private static BigDecimal readDecimal(Cell cell, DataFormatter fmt, String column) {
        String v = cell == null ? "" : fmt.formatCellValue(cell).trim().replace(",", "");
        if (v.isEmpty()) throw new ValidationException(column + " is empty");
        try {
            BigDecimal d = new BigDecimal(v);
            if (d.signum() < 0) throw new ValidationException(column + " cannot be negative");
            return d.setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            throw new ValidationException(column + " '" + v + "' is not a number");
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    //  GRANTS
    // ══════════════════════════════════════════════════════════════════════

    @Override
    public ElGrantResult grant(ElGrantRequest request, String grantedBy) {
        List<String> errors = new ArrayList<>();
        int granted = 0;
        // One transaction per employee: a balance problem for one must not undo the others.
        for (String empNo : new LinkedHashSet<>(request.getEmpNos())) {
            try {
                tx.executeWithoutResult(s -> grantOne(empNo, request, grantedBy));
                granted++;
            } catch (ValidationException | ResourceNotFoundException e) {
                errors.add(empNo + ": " + e.getMessage());
            }
        }
        return new ElGrantResult(granted, errors);
    }

    private void grantOne(String empNo, ElGrantRequest req, String grantedBy) {
        String payMonth = req.getPayMonth();
        prerequisiteGuard.assertAttendanceFinalized(payMonth, empNo, "an EL grant");
        boolean separate = EmpElEncashment.MODE_SEPARATE.equals(req.getPaymentMode());
        int idx = ElLedgerService.monthIndex(payMonth);
        EmpMaster emp = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found with id: " + empNo));

        YearMonth ym = YearMonth.parse(payMonth);
        EmpElLedger row = ledgerRepository
                .findByEmployee_EmpNoAndLedgerYearAndLedgerMonth(empNo, ym.getYear(), ym.getMonthValue())
                .orElseThrow(() -> new ValidationException("EL has not been calculated for " + payMonth
                        + " (finalize that month's attendance first)"));
        if (!Boolean.TRUE.equals(row.getIsEligible())) {
            throw new ValidationException("Not eligible yet: " + row.getClosingCumWorkedDays().toPlainString()
                    + " of " + ElLedgerService.ELIGIBILITY_DAYS + " worked days");
        }
        // Only a payslip grant has to beat the payroll run; a separate payment never goes through it.
        if (!separate && payrollRunRepository.existsActiveEntryForEmployee(payMonth, empNo)) {
            throw new ValidationException("Already in a payroll run for " + payMonth
                    + "; discard or revert that run first, or pay it as a separate payment");
        }
        if (encashmentRepository.findLive(empNo, payMonth).isPresent()) {
            throw new ValidationException("Already has an EL grant for " + payMonth + "; cancel it first");
        }

        BigDecimal max = maxGrantable(empNo, idx);
        BigDecimal days = req.getDays() != null ? req.getDays() : max;
        if (days.signum() <= 0) throw new ValidationException("No EL balance available to grant");
        if (days.compareTo(max) > 0) {
            throw new ValidationException("Only " + max.toPlainString() + " EL day(s) available, requested "
                    + days.toPlainString());
        }

        BigDecimal rate = req.getRatePerDay() != null ? req.getRatePerDay()
                : calculateSalaryRate(emp, salaryAssignmentRepository
                        .findFirstByEmployee_EmpNoAndStatusAndEffectiveToIsNull(empNo, "ACTIVE").orElse(null));

        encashmentRepository.save(EmpElEncashment.builder()
                .employee(emp)
                .payMonth(payMonth)
                .days(days)
                .ratePerDay(rate)
                .amount(days.multiply(rate).setScale(2, RoundingMode.HALF_UP))
                .status(EmpElEncashment.PENDING)
                .paymentMode(separate ? EmpElEncashment.MODE_SEPARATE : EmpElEncashment.MODE_PAYSLIP)
                .remarks(req.getRemarks())
                .grantedBy(grantedBy)
                .build());
        elLedgerService.rebuild(empNo);   // the month's encashed/closing columns now include this grant
    }

    /**
     * The most that can come out in this month: the lowest closing balance from this month onward,
     * because taking days now lowers every later balance too.
     */
    private BigDecimal maxGrantable(String empNo, int monthIndex) {
        return ledgerRepository.findAllForEmployee(empNo).stream()
                .filter(l -> l.monthIndex() >= monthIndex)
                .map(EmpElLedger::getClosingBalance)
                .min(Comparator.naturalOrder())
                .orElse(BigDecimal.ZERO);
    }

    @Override
    @Transactional
    public void cancelGrant(Long grantId) {
        EmpElEncashment g = encashmentRepository.findById(grantId)
                .orElseThrow(() -> new ResourceNotFoundException("EL grant not found with id: " + grantId));
        String empNo = g.getEmployee().getEmpNo();
        if (EmpElEncashment.PAID.equals(g.getStatus())) {
            throw new ValidationException(EmpElEncashment.MODE_SEPARATE.equals(g.getPaymentMode())
                    ? "This grant has been paid through Payment Distribution. Delete that payment record first."
                    : "This grant has been paid on a published payslip. Recall that payroll run first.");
        }
        if (!EmpElEncashment.PENDING.equals(g.getStatus())) {
            throw new ValidationException("This grant is already " + g.getStatus().toLowerCase() + ".");
        }
        if (!EmpElEncashment.MODE_SEPARATE.equals(g.getPaymentMode())
                && payrollRunRepository.existsActiveEntryForEmployee(g.getPayMonth(), empNo)) {
            throw new ValidationException("Employee is in a payroll run for " + g.getPayMonth()
                    + "; discard or revert that run before cancelling the grant.");
        }
        g.setStatus(EmpElEncashment.CANCELLED);
        encashmentRepository.save(g);
        elLedgerService.rebuild(empNo);
    }

    // ══════════════════════════════════════════════════════════════════════
    //  Rate
    // ══════════════════════════════════════════════════════════════════════

    /** Staff: 30% of monthly basic. Worker: the daily basic. Zero when there is no active assignment. */
    BigDecimal calculateSalaryRate(EmpMaster emp, EmpSalaryAssignment assignment) {
        if (assignment == null || assignment.getBasicSalary() == null) return BigDecimal.ZERO;
        BigDecimal basic = assignment.getBasicSalary();

        String categoryName = "";
        if (emp.getJobDetail() != null) {
            if (emp.getJobDetail().getSalaryCategory() != null) {
                categoryName = emp.getJobDetail().getSalaryCategory().getCategoryName();
            } else if (emp.getJobDetail().getCategory() != null) {
                categoryName = emp.getJobDetail().getCategory().getLookupValue();
            }
        }
        if ((categoryName == null || categoryName.isEmpty()) && assignment.getSalaryCategory() != null) {
            categoryName = assignment.getSalaryCategory().getCategoryName();
        }
        if (categoryName != null && categoryName.toUpperCase().contains("STAFF")) {
            return basic.multiply(BigDecimal.valueOf(0.30)).setScale(2, RoundingMode.HALF_UP);
        }
        return basic.setScale(2, RoundingMode.HALF_UP);
    }
}
