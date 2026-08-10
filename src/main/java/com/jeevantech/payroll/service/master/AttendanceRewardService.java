package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.master.AttendanceRewardDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface AttendanceRewardService {
    AttendanceRewardDTO createAttendanceReward(AttendanceRewardDTO dto);
    AttendanceRewardDTO updateAttendanceReward(Integer id, AttendanceRewardDTO dto);
    AttendanceRewardDTO getAttendanceRewardById(Integer id);
    Page<AttendanceRewardDTO> searchAttendanceRewards(String searchTerm, Integer categoryId, Pageable pageable);
    void deleteAttendanceReward(Integer id);
}
