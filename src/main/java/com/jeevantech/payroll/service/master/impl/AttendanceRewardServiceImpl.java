package com.jeevantech.payroll.service.master.impl;

import com.jeevantech.payroll.dto.master.AttendanceRewardDTO;
import com.jeevantech.payroll.entity.master.MasterAttendanceReward;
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

    @Override
    @Transactional
    public AttendanceRewardDTO createAttendanceReward(AttendanceRewardDTO dto) {
        MasterAttendanceReward entity = MasterAttendanceReward.builder()
                .description(dto.getDescription())
                .minLeaves(dto.getMinLeaves())
                .maxLeaves(dto.getMaxLeaves())
                .rewardAmount(dto.getRewardAmount())
                .status(dto.getStatus())
                .build();
        entity = repository.save(entity);
        return mapToDTO(entity);
    }

    @Override
    @Transactional
    public AttendanceRewardDTO updateAttendanceReward(Integer id, AttendanceRewardDTO dto) {
        MasterAttendanceReward entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance reward", "id", id));

        entity.setDescription(dto.getDescription());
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
    public Page<AttendanceRewardDTO> searchAttendanceRewards(String searchTerm, Pageable pageable) {
        Page<MasterAttendanceReward> page = repository.searchByTerm(searchTerm, pageable);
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

    private AttendanceRewardDTO mapToDTO(MasterAttendanceReward entity) {
        return AttendanceRewardDTO.builder()
                .id(entity.getId())
                .description(entity.getDescription())
                .minLeaves(entity.getMinLeaves())
                .maxLeaves(entity.getMaxLeaves())
                .rewardAmount(entity.getRewardAmount())
                .status(entity.getStatus())
                .build();
    }
}
