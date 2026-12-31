package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterWorkGrade;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MasterWorkGradeRepository extends JpaRepository<MasterWorkGrade, Integer> {

    // No collections in a paged graph: fetching them makes Hibernate read every row and page in
    // memory. They load in batches (default_batch_fetch_size) instead.
    @EntityGraph(attributePaths = {"division", "department"})
    @Query("SELECT w FROM MasterWorkGrade w WHERE LOWER(w.grade) LIKE LOWER(CONCAT('%', :searchTerm, '%'))")
    Page<MasterWorkGrade> search(@Param("searchTerm") String searchTerm, Pageable pageable);

    @EntityGraph(attributePaths = {"division", "department"})
    Page<MasterWorkGrade> findAll(Pageable pageable);

    @EntityGraph(attributePaths = {"division", "department", "workCapacities", "jobDetails"})
    List<MasterWorkGrade> findByIsActive(Integer isActive);

    /** Active grades with only their division and department, for callers that need nothing else. */
    @EntityGraph(attributePaths = {"division", "department"})
    @Query("SELECT w FROM MasterWorkGrade w WHERE w.isActive = 1")
    List<MasterWorkGrade> findActiveWithDivisionAndDepartment();

    /** The given grades with division, department and capacities in one query (no per-grade lazy loads). */
    @EntityGraph(attributePaths = {"division", "department", "workCapacities"})
    @Query("SELECT DISTINCT w FROM MasterWorkGrade w WHERE w.workGradeId IN :ids")
    List<MasterWorkGrade> findAllByIdWithCapacities(@Param("ids") java.util.Collection<Integer> ids);

    /** The given grades with division, department, capacities and job details in one query. */
    @EntityGraph(attributePaths = {"division", "department", "workCapacities", "jobDetails"})
    @Query("SELECT DISTINCT w FROM MasterWorkGrade w WHERE w.workGradeId IN :ids")
    List<MasterWorkGrade> findAllByIdWithDetails(@Param("ids") java.util.Collection<Integer> ids);

    boolean existsByGradeIgnoreCase(String grade);

    boolean existsByGradeIgnoreCaseAndWorkGradeIdNot(String grade, Integer workGradeId);
}
