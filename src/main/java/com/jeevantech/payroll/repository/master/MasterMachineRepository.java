package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterMachine;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MasterMachineRepository extends JpaRepository<MasterMachine, Integer> {
    
    @EntityGraph(attributePaths = {"division", "department"})
    @Query("SELECT m FROM MasterMachine m WHERE LOWER(m.machineName) LIKE LOWER(CONCAT('%', :searchTerm, '%'))")
    Page<MasterMachine> search(@Param("searchTerm") String searchTerm, Pageable pageable);

    @EntityGraph(attributePaths = {"division", "department"})
    Page<MasterMachine> findAll(Pageable pageable);

    @EntityGraph(attributePaths = {"division", "department"})
    List<MasterMachine> findByIsActive(Integer isActive);

    boolean existsByMachineNameIgnoreCase(String machineName);

    boolean existsByMachineNameIgnoreCaseAndMachineIdNot(String machineName, Integer machineId);
}
