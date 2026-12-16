package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.*;
import com.jeevantech.payroll.dto.response.tams.*;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterLeaveType;
import com.jeevantech.payroll.entity.master.MasterHoliday;
import com.jeevantech.payroll.entity.tams.EmpLeaveBalance;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.master.MasterHolidayRepository;
import com.jeevantech.payroll.repository.master.MasterLeaveTypeRepository;
import com.jeevantech.payroll.repository.tams.EmpLeaveBalanceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Service for managing Leave Types, Holidays, and Leave Balances.
 * 
 * Note: Leave Request management has been moved to LeaveRequestService
 * which uses the simplified single-table approach following market standards.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LeaveManagementService {

        private final com.jeevantech.payroll.service.process.PayrollPrerequisiteGuard prerequisiteGuard;
        private final MasterLeaveTypeRepository leaveTypeRepository;
        private final MasterHolidayRepository holidayRepository;
        private final MasterBranchRepository branchRepository;
        private final EmpMasterRepository empMasterRepository;
        private final EmpLeaveBalanceRepository leaveBalanceRepository;

        // ==================== Leave Type Management ====================

        @Transactional
        public LeaveTypeResponse createLeaveType(LeaveTypeRequest request) {
                log.info("Creating leave type with code: {}", request.getLeaveCode());

                if (leaveTypeRepository.existsByLeaveCode(request.getLeaveCode())) {
                        throw new DuplicateResourceException("LeaveType", "leaveCode", request.getLeaveCode());
                }

                MasterLeaveType leaveType = MasterLeaveType.builder()
                                .leaveCode(request.getLeaveCode())
                                .leaveName(request.getLeaveName())
                                .isPaid(request.getIsPaid() != null ? request.getIsPaid() : true)
                                .yearlyQuota(request.getYearlyQuota())
                                .isCarryForward(request.getIsCarryForward() != null ? request.getIsCarryForward()
                                                : false)
                                .maxCarryForwardDays(request.getMaxCarryForwardDays() != null
                                                ? request.getMaxCarryForwardDays()
                                                : 0)
                                .isEncashable(request.getIsEncashable() != null ? request.getIsEncashable() : false)
                                .maxEncashDays(request.getMaxEncashDays() != null ? request.getMaxEncashDays() : 0)
                                .maxConsecutiveDays(request.getMaxConsecutiveDays())
                                .minDaysNotice(request.getMinDaysNotice() != null ? request.getMinDaysNotice() : 0)
                                .requiresAttachment(request.getRequiresAttachment() != null
                                                ? request.getRequiresAttachment()
                                                : false)
                                .isActive(request.getIsActive() != null ? request.getIsActive() : true)
                                .build();

                leaveType = leaveTypeRepository.save(leaveType);
                log.info("Leave type created with ID: {}", leaveType.getLeaveTypeId());
                return mapToLeaveTypeResponse(leaveType);
        }

        @Transactional
        public LeaveTypeResponse updateLeaveType(Integer leaveTypeId, LeaveTypeRequest request) {
                log.info("Updating leave type with ID: {}", leaveTypeId);

                MasterLeaveType leaveType = leaveTypeRepository.findById(leaveTypeId)
                                .orElseThrow(() -> new ResourceNotFoundException("LeaveType", "leaveTypeId",
                                                leaveTypeId));

                if (!leaveType.getLeaveCode().equals(request.getLeaveCode()) &&
                                leaveTypeRepository.existsByLeaveCode(request.getLeaveCode())) {
                        throw new DuplicateResourceException("LeaveType", "leaveCode", request.getLeaveCode());
                }

                leaveType.setLeaveCode(request.getLeaveCode());
                leaveType.setLeaveName(request.getLeaveName());
                if (request.getIsPaid() != null)
                        leaveType.setIsPaid(request.getIsPaid());
                leaveType.setYearlyQuota(request.getYearlyQuota());
                if (request.getIsCarryForward() != null)
                        leaveType.setIsCarryForward(request.getIsCarryForward());
                if (request.getMaxCarryForwardDays() != null)
                        leaveType.setMaxCarryForwardDays(request.getMaxCarryForwardDays());
                if (request.getIsEncashable() != null)
                        leaveType.setIsEncashable(request.getIsEncashable());
                if (request.getMaxEncashDays() != null)
                        leaveType.setMaxEncashDays(request.getMaxEncashDays());
                leaveType.setMaxConsecutiveDays(request.getMaxConsecutiveDays());
                if (request.getMinDaysNotice() != null)
                        leaveType.setMinDaysNotice(request.getMinDaysNotice());
                if (request.getRequiresAttachment() != null)
                        leaveType.setRequiresAttachment(request.getRequiresAttachment());
                if (request.getIsActive() != null)
                        leaveType.setIsActive(request.getIsActive());

                leaveType = leaveTypeRepository.save(leaveType);
                return mapToLeaveTypeResponse(leaveType);
        }

        @Transactional(readOnly = true)
        public List<LeaveTypeResponse> getAllLeaveTypes(String search, Boolean isActive) {
                return leaveTypeRepository.searchLeaveTypes(search, isActive).stream()
                                .map(this::mapToLeaveTypeResponse)
                                .collect(Collectors.toList());
        }

        @Transactional(readOnly = true)
        public List<LeaveTypeResponse> getActiveLeaveTypes() {
                return leaveTypeRepository.findByIsActiveTrue().stream()
                                .map(this::mapToLeaveTypeResponse)
                                .collect(Collectors.toList());
        }

        @Transactional(readOnly = true)
        public LeaveTypeResponse getLeaveTypeById(Integer leaveTypeId) {
                MasterLeaveType leaveType = leaveTypeRepository.findById(leaveTypeId)
                                .orElseThrow(() -> new ResourceNotFoundException("LeaveType", "leaveTypeId",
                                                leaveTypeId));
                return mapToLeaveTypeResponse(leaveType);
        }

        // ==================== Holiday Management ====================

        @Transactional
        public HolidayResponse createHoliday(HolidayRequest request) {
                log.info("Creating holiday for branch {} on {}", request.getBranchId(), request.getHolidayDate());

                prerequisiteGuard.assertNoRunForBranch(request.getBranchId(), request.getHolidayDate(), "holidays");

                MasterBranch branch = branchRepository.findById(request.getBranchId())
                                .orElseThrow(() -> new ResourceNotFoundException("Branch", "branchId",
                                                request.getBranchId()));

                if (holidayRepository.existsByBranchBranchIdAndHolidayDate(request.getBranchId(),
                                request.getHolidayDate())) {
                        throw new DuplicateResourceException("Holiday", "date", request.getHolidayDate().toString());
                }

                MasterHoliday holiday = MasterHoliday.builder()
                                .branch(branch)
                                .holidayDate(request.getHolidayDate())
                                .holidayName(request.getHolidayName())
                                .isActive(request.getIsActive() != null ? request.getIsActive() : true)
                                .isRestrictedHoliday(request.getIsRestrictedHoliday() != null
                                                ? request.getIsRestrictedHoliday()
                                                : false)
                                .build();

                holiday = holidayRepository.save(holiday);
                log.info("Holiday created with ID: {}", holiday.getHolidayId());
                return mapToHolidayResponse(holiday);
        }

        @Transactional
        public HolidayResponse updateHoliday(Integer holidayId, HolidayRequest request) {
                log.info("Updating holiday with ID: {}", holidayId);

                MasterHoliday holiday = holidayRepository.findById(holidayId)
                                .orElseThrow(() -> new ResourceNotFoundException("Holiday", "holidayId", holidayId));

                if (!holiday.getHolidayDate().equals(request.getHolidayDate()) ||
                                !holiday.getBranch().getBranchId().equals(request.getBranchId())) {
                        if (holidayRepository.existsByBranchBranchIdAndHolidayDate(request.getBranchId(),
                                        request.getHolidayDate())) {
                                throw new DuplicateResourceException("Holiday", "date",
                                                request.getHolidayDate().toString());
                        }
                }

                MasterBranch branch = branchRepository.findById(request.getBranchId())
                                .orElseThrow(() -> new ResourceNotFoundException("Branch", "branchId",
                                                request.getBranchId()));

                prerequisiteGuard.assertNoRunForBranch(holiday.getBranch().getBranchId(), holiday.getHolidayDate(), "holidays");
                prerequisiteGuard.assertNoRunForBranch(request.getBranchId(), request.getHolidayDate(), "holidays");

                holiday.setBranch(branch);
                holiday.setHolidayDate(request.getHolidayDate());
                holiday.setHolidayName(request.getHolidayName());
                if (request.getIsActive() != null)
                        holiday.setIsActive(request.getIsActive());
                if (request.getIsRestrictedHoliday() != null)
                        holiday.setIsRestrictedHoliday(request.getIsRestrictedHoliday());

                holiday = holidayRepository.save(holiday);
                return mapToHolidayResponse(holiday);
        }

        @Transactional
        public void deleteHoliday(Integer holidayId) {
                log.info("Deleting holiday with ID: {}", holidayId);
                MasterHoliday holiday = holidayRepository.findById(holidayId)
                                .orElseThrow(() -> new ResourceNotFoundException("Holiday", "holidayId", holidayId));
                prerequisiteGuard.assertNoRunForBranch(holiday.getBranch().getBranchId(), holiday.getHolidayDate(), "holidays");
                holidayRepository.delete(holiday);
        }

        @Transactional(readOnly = true)
        public List<HolidayResponse> getHolidaysByBranch(Integer branchId) {
                return holidayRepository.findByBranchBranchIdAndIsActiveTrue(branchId).stream()
                                .map(this::mapToHolidayResponse)
                                .collect(Collectors.toList());
        }

        @Transactional(readOnly = true)
        public List<HolidayResponse> getHolidaysByBranchAndYear(Integer branchId, Integer year) {
                return holidayRepository.findByBranchAndYear(branchId, year).stream()
                                .map(this::mapToHolidayResponse)
                                .collect(Collectors.toList());
        }

        @Transactional(readOnly = true)
        public List<HolidayResponse> filterHolidays(Integer branchId, Integer year, Integer month, String search) {
                // If month is provided from UI (0-11), convert to SQL month (1-12)
                Integer sqlMonth = month != null ? month + 1 : null;
                return holidayRepository.filterHolidays(branchId, year, sqlMonth, search).stream()
                                .map(this::mapToHolidayResponse)
                                .collect(Collectors.toList());
        }

        @Transactional(readOnly = true)
        public List<HolidayResponse> getRestrictedHolidaysByBranchAndYear(Integer branchId, Integer year) {
                return holidayRepository.findRestrictedHolidaysByBranchAndYear(branchId, year).stream()
                                .map(this::mapToHolidayResponse)
                                .collect(Collectors.toList());
        }

        @Transactional(readOnly = true)
        public List<HolidayResponse> getMandatoryHolidaysByBranchAndYear(Integer branchId, Integer year) {
                return holidayRepository.findMandatoryHolidaysByBranchAndYear(branchId, year).stream()
                                .map(this::mapToHolidayResponse)
                                .collect(Collectors.toList());
        }

        // ==================== Leave Balance Management ====================

        /**
         * Batch leave balance aggregation for all leave types for a user, including
         * pending requests.
         */
        @Transactional(readOnly = true)
        public List<LeaveBalanceResponse> getLeaveBalanceWithPending(String empNo, String financialYear) {
                List<EmpLeaveBalance> balances = leaveBalanceRepository.findByEmployeeAndYearWithLeaveType(empNo,
                                financialYear);
                EmpMaster employee = empMasterRepository.findById(empNo)
                                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", empNo));

                return balances.stream().map(b -> {
                        LeaveBalanceResponse resp = mapToLeaveBalanceResponse(b, employee);
                        
                        // Remaining count is visual (Total Available after pending is considered)
                        // In our model (Option 2), AvailableBalance is already calculated as (Opening - Utilized - Pending)
                        resp.setRemainingCount(resp.getAvailableBalance());
                        
                        return resp;
                }).collect(Collectors.toList());
        }

        @Transactional
        public LeaveBalanceResponse initializeLeaveBalance(String empNo, Integer leaveTypeId, String financialYear) {
                EmpMaster employee = empMasterRepository.findById(empNo)
                                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", empNo));

                MasterLeaveType leaveType = leaveTypeRepository.findById(leaveTypeId)
                                .orElseThrow(() -> new ResourceNotFoundException("LeaveType", "leaveTypeId",
                                                leaveTypeId));

                if (leaveBalanceRepository.existsByEmployeeEmpNoAndLeaveTypeLeaveTypeIdAndFinancialYear(
                                empNo, leaveTypeId, financialYear)) {
                        throw new DuplicateResourceException("LeaveBalance", "employee-leaveType-year",
                                        empNo + "-" + leaveTypeId + "-" + financialYear);
                }

                EmpLeaveBalance balance = EmpLeaveBalance.builder()
                                .employee(employee)
                                .leaveType(leaveType)
                                .financialYear(financialYear)
                                .openingBalance(BigDecimal.valueOf(leaveType.getYearlyQuota()))
                                .accruedCount(BigDecimal.ZERO)
                                .utilizedCount(BigDecimal.ZERO)
                                .lapsedCount(BigDecimal.ZERO)
                                .encashedCount(BigDecimal.ZERO)
                                .closingBalance(BigDecimal.valueOf(leaveType.getYearlyQuota()))
                                .build();

                balance = leaveBalanceRepository.save(balance);
                return mapToLeaveBalanceResponse(balance, employee);
        }

        // ==================== Helper Methods ====================

        private LeaveTypeResponse mapToLeaveTypeResponse(MasterLeaveType leaveType) {
                return LeaveTypeResponse.builder()
                                .leaveTypeId(leaveType.getLeaveTypeId())
                                .leaveCode(leaveType.getLeaveCode())
                                .leaveName(leaveType.getLeaveName())
                                .isPaid(leaveType.getIsPaid())
                                .yearlyQuota(leaveType.getYearlyQuota())
                                .isCarryForward(leaveType.getIsCarryForward())
                                .maxCarryForwardDays(leaveType.getMaxCarryForwardDays())
                                .isEncashable(leaveType.getIsEncashable())
                                .maxEncashDays(leaveType.getMaxEncashDays())
                                .maxConsecutiveDays(leaveType.getMaxConsecutiveDays())
                                .minDaysNotice(leaveType.getMinDaysNotice())
                                .requiresAttachment(leaveType.getRequiresAttachment())
                                .isActive(leaveType.getIsActive())
                                .createdBy(leaveType.getCreatedBy())
                                .createdDateTime(leaveType.getCreatedDateTime())
                                .updatedBy(leaveType.getUpdatedBy())
                                .updatedDateTime(leaveType.getUpdatedDateTime())
                                .build();
        }

        private HolidayResponse mapToHolidayResponse(MasterHoliday holiday) {
                return HolidayResponse.builder()
                                .holidayId(holiday.getHolidayId())
                                .branchId(holiday.getBranch().getBranchId())
                                .branchName(holiday.getBranch().getBranchName())
                                .holidayDate(holiday.getHolidayDate())
                                .holidayName(holiday.getHolidayName())
                                .dayOfWeek(holiday.getHolidayDate().getDayOfWeek().toString())
                                .isActive(holiday.getIsActive())
                                .isRestrictedHoliday(holiday.getIsRestrictedHoliday())
                                .createdBy(holiday.getCreatedBy())
                                .createdDateTime(holiday.getCreatedDateTime())
                                .updatedBy(holiday.getUpdatedBy())
                                .updatedDateTime(holiday.getUpdatedDateTime())
                                .build();
        }

        private LeaveBalanceResponse mapToLeaveBalanceResponse(EmpLeaveBalance balance, EmpMaster employee) {
                return LeaveBalanceResponse.builder()
                                .balanceId(balance.getBalanceId())
                                .empNo(employee.getEmpNo())
                                .empName(employee.getEmpName())
                                .leaveTypeId(balance.getLeaveType().getLeaveTypeId())
                                .leaveCode(balance.getLeaveType().getLeaveCode())
                                .leaveName(balance.getLeaveType().getLeaveName())
                                .financialYear(balance.getFinancialYear())
                                .openingBalance(balance.getOpeningBalance())
                                .accruedCount(balance.getAccruedCount())
                                .utilizedCount(balance.getUtilizedCount())
                                .lapsedCount(balance.getLapsedCount())
                                .encashedCount(balance.getEncashedCount())
                                .closingBalance(balance.getClosingBalance())
                                .availableBalance(balance.getAvailableBalance())
                                .pendingCount(balance.getPendingCount())
                                .updatedDateTime(balance.getUpdatedDateTime())
                                .build();
        }
}
