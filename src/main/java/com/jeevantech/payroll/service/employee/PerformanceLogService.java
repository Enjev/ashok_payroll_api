package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.employee.PerformanceLogDTO;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.employee.EmpPerformanceLog;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpPerformanceLogRepository;
import com.jeevantech.payroll.service.storage.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Slf4j
@Service
@RequiredArgsConstructor
public class PerformanceLogService {

    private final EmpPerformanceLogRepository performanceLogRepository;
    private final EmpMasterRepository empMasterRepository;
    private final FileStorageService fileStorageService;

    @Transactional
    public PerformanceLogDTO createLog(PerformanceLogDTO dto, String managerEmpNo) {
        log.info("Creating performance log for employee: {}", dto.getEmpNo());
        
        EmpMaster employee = empMasterRepository.findById(dto.getEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found with empNo: " + dto.getEmpNo()));

        EmpPerformanceLog logEntity = EmpPerformanceLog.builder()
                .employee(employee)
                .managerEmpNo(managerEmpNo)
                .logType(dto.getLogType())
                .title(dto.getTitle())
                .description(dto.getDescription())
                .logDate(dto.getLogDate())
                .imageUrl(dto.getImageUrl())
                .build();

        EmpPerformanceLog savedLog = performanceLogRepository.save(logEntity);
        return mapToDTO(savedLog);
    }

    @Transactional(readOnly = true)
    public Page<PerformanceLogDTO> getLogsForManager(
            String managerEmpNo, 
            String search, 
            LocalDate startDate, 
            LocalDate endDate, 
            Integer branchId, 
            Integer divisionId, 
            Integer departmentId,
            Integer designationId,
            Integer categoryId,
            Pageable pageable) {
        Page<EmpPerformanceLog> logsPage = performanceLogRepository.findByManagerEmpNoAndFilters(
                managerEmpNo, search, startDate, endDate, branchId, divisionId, departmentId, designationId, categoryId, pageable);
        return logsPage.map(this::mapToDTO);
    }

    @Transactional(readOnly = true)
    public Page<PerformanceLogDTO> getAllLogs(
            String search, 
            LocalDate startDate, 
            LocalDate endDate, 
            Integer branchId, 
            Integer divisionId, 
            Integer departmentId,
            Integer designationId,
            Integer categoryId,
            String empNo,
            Pageable pageable) {
        Page<EmpPerformanceLog> logsPage = performanceLogRepository.findAllWithFilters(
                search, startDate, endDate, branchId, divisionId, departmentId, designationId, categoryId, empNo, pageable);
        return logsPage.map(this::mapToDTO);
    }

    @Transactional
    public PerformanceLogDTO updateLog(Long id, PerformanceLogDTO dto, String managerEmpNo, boolean isAdmin) {
        EmpPerformanceLog logEntity = performanceLogRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Performance Log not found with id: " + id));

        // Ensure that the log belongs to the logged-in manager (or allow HR/Admin bypass)
        if (!isAdmin && logEntity.getManagerEmpNo() != null && !logEntity.getManagerEmpNo().equals(managerEmpNo)) {
            throw new AccessDeniedException("You are not authorized to update this performance log");
        }

        // If employee changes (rare but possible)
        if (!logEntity.getEmployee().getEmpNo().equals(dto.getEmpNo())) {
            EmpMaster employee = empMasterRepository.findById(dto.getEmpNo())
                    .orElseThrow(() -> new ResourceNotFoundException("Employee not found with empNo: " + dto.getEmpNo()));
            logEntity.setEmployee(employee);
        }

        logEntity.setLogType(dto.getLogType());
        logEntity.setTitle(dto.getTitle());
        logEntity.setDescription(dto.getDescription());
        logEntity.setLogDate(dto.getLogDate());
        logEntity.setImageUrl(dto.getImageUrl());

        EmpPerformanceLog savedLog = performanceLogRepository.save(logEntity);
        return mapToDTO(savedLog);
    }

    @Transactional
    public void deleteLog(Long id, String managerEmpNo, boolean isAdmin) {
        EmpPerformanceLog logEntity = performanceLogRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Performance Log not found with id: " + id));

        if (!isAdmin && logEntity.getManagerEmpNo() != null && !logEntity.getManagerEmpNo().equals(managerEmpNo)) {
            throw new AccessDeniedException("You are not authorized to delete this performance log");
        }

        performanceLogRepository.delete(logEntity);
    }

    @Transactional(readOnly = true)
    public Page<PerformanceLogDTO> getLogsByEmployee(String empNo, Pageable pageable) {
        return performanceLogRepository.findByEmployeeEmpNo(empNo, pageable)
                .map(this::mapToDTO);
    }

    private PerformanceLogDTO mapToDTO(EmpPerformanceLog entity) {
        String empName = entity.getEmployee().getEmpName();
        if (empName == null || empName.isBlank()) {
            empName = entity.getEmployee().getFirstName() + (entity.getEmployee().getLastName() != null ? " " + entity.getEmployee().getLastName() : "");
        }
        return PerformanceLogDTO.builder()
                .id(entity.getId())
                .empNo(entity.getEmployee().getEmpNo())
                .empName(empName)
                .managerEmpNo(entity.getManagerEmpNo())
                .logType(entity.getLogType())
                .title(entity.getTitle())
                .description(entity.getDescription())
                .logDate(entity.getLogDate())
                .imageUrl(fileStorageService.toPresignedUrl(entity.getImageUrl()))
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}
