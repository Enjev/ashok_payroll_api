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

    @Query("SELECT t FROM MasterTask t LEFT JOIN t.division d LEFT JOIN t.department dp "
            + "WHERE (:divisionId IS NULL OR t.divisionId = :divisionId) "
            + "AND (:departmentId IS NULL OR t.departmentId = :departmentId) "
            + "AND (:searchTerm IS NULL OR LOWER(t.taskName) LIKE LOWER(CONCAT('%', CAST(:searchTerm AS string), '%')) "
            + "OR LOWER(d.lookupValue) LIKE LOWER(CONCAT('%', CAST(:searchTerm AS string), '%')) "
            + "OR LOWER(dp.lookupValue) LIKE LOWER(CONCAT('%', CAST(:searchTerm AS string), '%')))")
    Page<MasterTask> search(@Param("searchTerm") String searchTerm,
                            @Param("divisionId") Long divisionId,
                            @Param("departmentId") Long departmentId,
                            Pageable pageable);

    List<MasterTask> findByIsActiveOrderByTaskNameAsc(Integer isActive);

    boolean existsByTaskNameIgnoreCase(String taskName);

    boolean existsByTaskNameIgnoreCaseAndTaskIdNot(String taskName, Integer taskId);
}
