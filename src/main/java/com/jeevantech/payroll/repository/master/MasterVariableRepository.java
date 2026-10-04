package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterVariable;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface MasterVariableRepository extends JpaRepository<MasterVariable, Integer> {

    /**
     * Check if a variable with the same name exists (case-insensitive)
     * Used for CREATE validation
     */
    @Query("SELECT CASE WHEN COUNT(v) > 0 THEN true ELSE false END FROM MasterVariable v " +
           "WHERE LOWER(v.variableName) = LOWER(:variableName)")
    boolean existsByVariableNameIgnoreCase(@Param("variableName") String variableName);

    /**
     * Check if a variable with the same name exists excluding current record (case-insensitive)
     * Used for UPDATE validation
     */
    @Query("SELECT CASE WHEN COUNT(v) > 0 THEN true ELSE false END FROM MasterVariable v " +
           "WHERE LOWER(v.variableName) = LOWER(:variableName) AND v.id != :excludeId")
    boolean existsByVariableNameIgnoreCaseExcludingId(
        @Param("variableName") String variableName,
        @Param("excludeId") Integer excludeId
    );
    
    /**
     * Search variables with case-insensitive search on variable name.
     */
    @Query("SELECT v FROM MasterVariable v " +
           "WHERE (:searchTerm IS NULL OR :searchTerm = '' OR " +
           "       LOWER(v.variableName) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<MasterVariable> searchVariables(
        @Param("searchTerm") String searchTerm,
        Pageable pageable
    );
    
    /**
     * Count salary structures using this variable.
     * Used for deactivation validation.
     */
    @Query("SELECT COUNT(s) FROM MasterSalaryStructure s WHERE s.variable.id = :variableId")
    long countSalaryStructuresByVariable(@Param("variableId") Integer variableId);

    /**
     * Find active variables by type and status.
     */
    List<MasterVariable> findByTypeAndStatus(Integer type, Integer status);

    // ---- In-use checks (one count query per usage kind) -------------------------------------

    @Query("SELECT COUNT(a) FROM SalaryAssignmentVariable a WHERE a.variable.id = :variableId")
    long countSalaryAssignmentsByVariable(@Param("variableId") Integer variableId);

    @Query("SELECT COUNT(f) FROM MasterFoodDeduction f WHERE f.variable.id = :variableId AND (f.status IS NULL OR f.status <> 0)")
    long countActiveFoodRulesByVariable(@Param("variableId") Integer variableId);

    @Query("SELECT COUNT(t) FROM MasterTravelDeduction t WHERE t.variable.id = :variableId AND (t.status IS NULL OR t.status <> 0)")
    long countActiveTravelRulesByVariable(@Param("variableId") Integer variableId);

    @Query("SELECT COUNT(r) FROM MasterAttendanceReward r WHERE r.variable.id = :variableId AND (r.status IS NULL OR r.status <> 0)")
    long countActiveAttendanceRewardsByVariable(@Param("variableId") Integer variableId);

    @Query("SELECT COUNT(e) FROM EmpAllowanceDeduction e WHERE e.variableId = :variableId AND e.status = 'ACTIVE'")
    long countActiveAllowanceDeductionAssignmentsByVariable(@Param("variableId") Integer variableId);
}
