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

    @EntityGraph(attributePaths = {"division", "department", "workCapacities", "jobDetails"})
    @Query("SELECT w FROM MasterWorkGrade w WHERE LOWER(w.grade) LIKE LOWER(CONCAT('%', :searchTerm, '%'))")
    Page<MasterWorkGrade> search(@Param("searchTerm") String searchTerm, Pageable pageable);

    @EntityGraph(attributePaths = {"division", "department", "workCapacities", "jobDetails"})
    Page<MasterWorkGrade> findAll(Pageable pageable);

    @EntityGraph(attributePaths = {"division", "department", "workCapacities", "jobDetails"})
    List<MasterWorkGrade> findByIsActive(Integer isActive);

    boolean existsByGradeIgnoreCase(String grade);

    boolean existsByGradeIgnoreCaseAndWorkGradeIdNot(String grade, Integer workGradeId);
}
