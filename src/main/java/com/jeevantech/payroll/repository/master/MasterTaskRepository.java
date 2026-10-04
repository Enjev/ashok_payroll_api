package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterTask;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MasterTaskRepository extends JpaRepository<MasterTask, Integer> {

    @Query("SELECT t FROM MasterTask t WHERE LOWER(t.taskName) LIKE LOWER(CONCAT('%', :searchTerm, '%'))")
    Page<MasterTask> search(@Param("searchTerm") String searchTerm, Pageable pageable);

    List<MasterTask> findByIsActiveOrderByTaskNameAsc(Integer isActive);

    boolean existsByTaskNameIgnoreCase(String taskName);

    boolean existsByTaskNameIgnoreCaseAndTaskIdNot(String taskName, Integer taskId);
}
