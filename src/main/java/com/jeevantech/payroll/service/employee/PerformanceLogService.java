package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.employee.PerformanceLogDTO;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.employee.EmpPerformanceLog;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpPerformanceLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PerformanceLogService {

    private final EmpPerformanceLogRepository performanceLogRepository;
    private final EmpMasterRepository empMasterRepository;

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

    public Page<PerformanceLogDTO> getLogsForManager(String managerEmpNo, String search, Pageable pageable) {
        Page<EmpPerformanceLog> logsPage = performanceLogRepository.findByManagerEmpNoAndSearch(managerEmpNo, search, pageable);
        return logsPage.map(this::mapToDTO);
    }

    public Page<PerformanceLogDTO> getAllLogs(String search, Pageable pageable) {
        Page<EmpPerformanceLog> logsPage = performanceLogRepository.findAllWithSearch(search, pageable);
        return logsPage.map(this::mapToDTO);
    }

    @Transactional
    public PerformanceLogDTO updateLog(Long id, PerformanceLogDTO dto, String managerEmpNo) {
        EmpPerformanceLog logEntity = performanceLogRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Performance Log not found with id: " + id));

        // Ensure that the log belongs to the logged-in manager (or optionally allow HR/Admin bypass)
        if (!logEntity.getManagerEmpNo().equals(managerEmpNo)) {
            throw new IllegalArgumentException("You are not authorized to update this performance log");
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
        if (dto.getImageUrl() != null) {
            logEntity.setImageUrl(dto.getImageUrl());
        }

        EmpPerformanceLog savedLog = performanceLogRepository.save(logEntity);
        return mapToDTO(savedLog);
    }

    @Transactional
    public void deleteLog(Long id, String managerEmpNo) {
        EmpPerformanceLog logEntity = performanceLogRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Performance Log not found with id: " + id));

        if (!logEntity.getManagerEmpNo().equals(managerEmpNo)) {
            throw new IllegalArgumentException("You are not authorized to delete this performance log");
        }

        performanceLogRepository.delete(logEntity);
    }

    private PerformanceLogDTO mapToDTO(EmpPerformanceLog entity) {
        return PerformanceLogDTO.builder()
                .id(entity.getId())
                .empNo(entity.getEmployee().getEmpNo())
                .empName(entity.getEmployee().getFirstName() + (entity.getEmployee().getLastName() != null ? " " + entity.getEmployee().getLastName() : ""))
                .managerEmpNo(entity.getManagerEmpNo())
                .logType(entity.getLogType())
                .title(entity.getTitle())
                .description(entity.getDescription())
                .logDate(entity.getLogDate())
                .imageUrl(entity.getImageUrl())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}
