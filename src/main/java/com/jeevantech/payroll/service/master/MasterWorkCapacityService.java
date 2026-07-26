package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.master.MasterWorkCapacityDto;
import org.springframework.data.domain.Page;

import java.util.List;

public interface MasterWorkCapacityService {

    MasterWorkCapacityDto createWorkCapacity(MasterWorkCapacityDto dto);

    MasterWorkCapacityDto updateWorkCapacity(Integer capacityId, MasterWorkCapacityDto dto);

    MasterWorkCapacityDto getWorkCapacityById(Integer capacityId);

    Page<MasterWorkCapacityDto> searchWorkCapacity(String search, int page, int size);

    List<MasterWorkCapacityDto> getAllActiveWorkCapacities();
}
