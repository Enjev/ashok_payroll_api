package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterEduTree;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MasterEduTreeRepository extends JpaRepository<MasterEduTree, Integer> {

    List<MasterEduTree> findByNodeType(String nodeType);

    List<MasterEduTree> findByParentNodeId(Integer parentNodeId);

    @Query("SELECT e FROM MasterEduTree e WHERE e.parentNodeId IS NULL")
    List<MasterEduTree> findRootNodes();

    @Query("SELECT e FROM MasterEduTree e WHERE e.nodeType = :nodeType AND e.nodeName LIKE %:searchTerm%")
    List<MasterEduTree> searchByNodeTypeAndName(
        @Param("nodeType") String nodeType,
        @Param("searchTerm") String searchTerm
    );
    
    @Query("SELECT e FROM MasterEduTree e WHERE LOWER(e.nodeName) = LOWER(:nodeName)")
    java.util.Optional<MasterEduTree> findByNodeName(@Param("nodeName") String nodeName);

    // ===== Duplicate Check Methods =====
    
    /**
     * Check if a UNIVERSITY with the same name exists (case-insensitive)
     * Used for CREATE validation
     */
    @Query("SELECT CASE WHEN COUNT(e) > 0 THEN true ELSE false END FROM MasterEduTree e " +
           "WHERE LOWER(e.nodeName) = LOWER(:nodeName) AND e.nodeType = 'UNIVERSITY'")
    boolean existsUniversityByNameIgnoreCase(@Param("nodeName") String nodeName);

    /**
     * Check if a UNIVERSITY with the same name exists excluding current record (case-insensitive)
     * Used for UPDATE validation
     */
    @Query("SELECT CASE WHEN COUNT(e) > 0 THEN true ELSE false END FROM MasterEduTree e " +
           "WHERE LOWER(e.nodeName) = LOWER(:nodeName) AND e.nodeType = 'UNIVERSITY' " +
           "AND e.eduNodeId != :excludeId")
    boolean existsUniversityByNameIgnoreCaseExcludingId(
        @Param("nodeName") String nodeName, 
        @Param("excludeId") Integer excludeId);

    /**
     * Check if an INSTITUTION with the same name exists under the same parent (case-insensitive)
     * Used for CREATE validation
     */
    @Query("SELECT CASE WHEN COUNT(e) > 0 THEN true ELSE false END FROM MasterEduTree e " +
           "WHERE LOWER(e.nodeName) = LOWER(:nodeName) AND e.nodeType = 'INSTITUTION' " +
           "AND e.parentNodeId = :parentNodeId")
    boolean existsInstitutionByNameAndParentIgnoreCase(
        @Param("nodeName") String nodeName, 
        @Param("parentNodeId") Integer parentNodeId);

    /**
     * Check if an INSTITUTION with the same name exists under the same parent excluding current record
     * Used for UPDATE validation
     */
    @Query("SELECT CASE WHEN COUNT(e) > 0 THEN true ELSE false END FROM MasterEduTree e " +
           "WHERE LOWER(e.nodeName) = LOWER(:nodeName) AND e.nodeType = 'INSTITUTION' " +
           "AND e.parentNodeId = :parentNodeId AND e.eduNodeId != :excludeId")
    boolean existsInstitutionByNameAndParentIgnoreCaseExcludingId(
        @Param("nodeName") String nodeName, 
        @Param("parentNodeId") Integer parentNodeId,
        @Param("excludeId") Integer excludeId);
    
    /**
     * Search universities with case-insensitive search on node name.
     */
    @Query("SELECT e FROM MasterEduTree e " +
           "WHERE e.nodeType = 'UNIVERSITY' " +
           "AND (:searchTerm IS NULL OR :searchTerm = '' OR " +
           "     LOWER(e.nodeName) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<MasterEduTree> searchUniversities(
        @Param("searchTerm") String searchTerm,
        Pageable pageable
    );
}

