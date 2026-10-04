package com.jeevantech.payroll.service.master.impl;

import com.jeevantech.payroll.dto.master.AttendanceRewardDTO;
import com.jeevantech.payroll.entity.master.MasterAttendanceReward;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.master.MasterAttendanceRewardRepository;
import com.jeevantech.payroll.service.master.AttendanceRewardService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AttendanceRewardServiceImpl implements AttendanceRewardService {

    private final MasterAttendanceRewardRepository repository;
    private final com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository categoryRepository;
    private final com.jeevantech.payroll.repository.master.MasterVariableRepository variableRepository;

    @Override
    @Transactional
    public AttendanceRewardDTO createAttendanceReward(AttendanceRewardDTO dto) {
        validateReward(dto, null);
        MasterAttendanceReward entity = new MasterAttendanceReward();
        MasterSalaryCategory category = categoryRepository.findById(dto.getSalaryCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Salary category", "id", dto.getSalaryCategoryId()));
        entity.setSalaryCategory(category);
        
        entity.setVariableType(dto.getVariableType() != null ? dto.getVariableType() : 1);
        
        MasterVariable variable = variableRepository.findById(dto.getVariableId())
                .orElseThrow(() -> new ResourceNotFoundException("Variable", "id", dto.getVariableId()));
        entity.setVariable(variable);

        entity.setMinLeaves(dto.getMinLeaves());
        entity.setMaxLeaves(dto.getMaxLeaves());
        entity.setRewardAmount(dto.getRewardAmount());
        entity.setStatus(dto.getStatus());
        entity = repository.save(entity);
        return mapToDTO(entity);
    }

    @Override
    @Transactional
    public AttendanceRewardDTO updateAttendanceReward(Integer id, AttendanceRewardDTO dto) {
        validateReward(dto, id);
        MasterAttendanceReward entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance reward", "id", id));

        MasterSalaryCategory category = categoryRepository.findById(dto.getSalaryCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Salary category", "id", dto.getSalaryCategoryId()));
        entity.setSalaryCategory(category);
        
        entity.setVariableType(dto.getVariableType() != null ? dto.getVariableType() : 1);
        
        MasterVariable variable = variableRepository.findById(dto.getVariableId())
                .orElseThrow(() -> new ResourceNotFoundException("Variable", "id", dto.getVariableId()));
        entity.setVariable(variable);
        entity.setMinLeaves(dto.getMinLeaves());
        entity.setMaxLeaves(dto.getMaxLeaves());
        entity.setRewardAmount(dto.getRewardAmount());
        entity.setStatus(dto.getStatus());

        entity = repository.save(entity);
        return mapToDTO(entity);
    }

    @Override
    public AttendanceRewardDTO getAttendanceRewardById(Integer id) {
        // H3 fix
        MasterAttendanceReward entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance reward", "id", id));
        return mapToDTO(entity);
    }

    @Override
    public Page<AttendanceRewardDTO> searchAttendanceRewards(String searchTerm, Integer categoryId, Pageable pageable) {
        Page<MasterAttendanceReward> page = repository.searchByTerm(searchTerm, categoryId, pageable);
        return page.map(this::mapToDTO);
    }

    @Override
    @Transactional
    public void deleteAttendanceReward(Integer id) {
        // H4 fix: verify existence first so callers get 404 rather than an uncaught 500
        repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance reward", "id", id));
        repository.deleteById(id);
    }

    private void validateReward(AttendanceRewardDTO dto, Integer excludeId) {
        if (dto.getMinLeaves() == null || dto.getMaxLeaves() == null) {
            throw new com.jeevantech.payroll.exception.ValidationException("Minimum and maximum leaves are required");
        }
        if (dto.getMinLeaves().compareTo(dto.getMaxLeaves()) > 0) {
            throw new com.jeevantech.payroll.exception.ValidationException("Minimum leaves cannot be greater than maximum leaves");
        }
        
        // Only an active band can clash with an active band. One reward is paid per employee, so
        // bands must be separate (a touching pair such as 0-1 and 1.01-2 is fine).
        if (dto.getStatus() != null && dto.getStatus() != 1) {
            return;
        }
        java.util.List<MasterAttendanceReward> existing = repository.findActiveByCategoryId(dto.getSalaryCategoryId()).stream()
            .filter(r -> excludeId == null || !r.getId().equals(excludeId))
            .toList();

        for (MasterAttendanceReward r : existing) {
            if (dto.getMinLeaves().compareTo(r.getMaxLeaves()) <= 0 && dto.getMaxLeaves().compareTo(r.getMinLeaves()) >= 0) {
                throw new com.jeevantech.payroll.exception.ValidationException(
                        "Leave range overlaps with an existing active band in this category ("
                        + r.getMinLeaves().stripTrailingZeros().toPlainString() + " to "
                        + r.getMaxLeaves().stripTrailingZeros().toPlainString()
                        + "). Only one reward is paid per employee, so bands must not overlap.");
            }
        }
    }

    private AttendanceRewardDTO mapToDTO(MasterAttendanceReward entity) {
        return AttendanceRewardDTO.builder()
                .id(entity.getId())
                .salaryCategoryId(entity.getSalaryCategory() != null ? entity.getSalaryCategory().getId() : null)
                .salaryCategoryName(entity.getSalaryCategory() != null ? entity.getSalaryCategory().getCategoryName() : null)
                .variableType(entity.getVariableType())
                .variableId(entity.getVariable() != null ? entity.getVariable().getId() : null)
                .variableName(entity.getVariable() != null ? entity.getVariable().getVariableName() : null)
                .minLeaves(entity.getMinLeaves())
                .maxLeaves(entity.getMaxLeaves())
                .rewardAmount(entity.getRewardAmount())
                .status(entity.getStatus())
                .build();
    }
}
