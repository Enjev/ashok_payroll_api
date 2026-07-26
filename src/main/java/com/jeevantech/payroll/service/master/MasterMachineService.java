package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.MachineRequest;
import com.jeevantech.payroll.dto.response.master.MachineResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface MasterMachineService {
    MachineResponse createMachine(MachineRequest request);
    MachineResponse updateMachine(Integer id, MachineRequest request);
    MachineResponse getMachineById(Integer id);
    void deleteMachine(Integer id);
    Page<MachineResponse> searchMachines(String search, Pageable pageable);
    List<MachineResponse> getActiveMachines();
}
