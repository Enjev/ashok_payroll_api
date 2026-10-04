package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterGeoTree;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MasterGeoTreeRepository extends JpaRepository<MasterGeoTree, Integer> {

    List<MasterGeoTree> findByNodeType(String nodeType);

    List<MasterGeoTree> findByParentGeoId(Integer parentGeoId);

    List<MasterGeoTree> findByNodeTypeAndParentGeoId(String nodeType, Integer parentGeoId);

    @Query("SELECT g FROM MasterGeoTree g WHERE g.parentGeoId IS NULL")
    List<MasterGeoTree> findRootNodes();

    @Query("SELECT g FROM MasterGeoTree g WHERE g.nodeType = :nodeType AND g.nodeName LIKE %:searchTerm%")
    List<MasterGeoTree> searchByNodeTypeAndName(
        @Param("nodeType") String nodeType,
        @Param("searchTerm") String searchTerm
    );
    
    @Query("SELECT g FROM MasterGeoTree g WHERE LOWER(g.nodeName) = LOWER(:nodeName)")
    java.util.Optional<MasterGeoTree> findByNodeName(@Param("nodeName") String nodeName);

    @Query("SELECT CASE WHEN COUNT(g) > 0 THEN true ELSE false END FROM MasterGeoTree g " +
           "WHERE LOWER(TRIM(g.nodeName)) = LOWER(TRIM(:nodeName)) AND UPPER(g.nodeType) = UPPER(:nodeType) " +
           "AND g.parentGeoId IS NULL")
    boolean existsByNodeTypeAndNodeNameIgnoreCaseAndParentGeoIdIsNull(
            @Param("nodeType") String nodeType,
            @Param("nodeName") String nodeName);

    @Query("SELECT CASE WHEN COUNT(g) > 0 THEN true ELSE false END FROM MasterGeoTree g " +
           "WHERE LOWER(TRIM(g.nodeName)) = LOWER(TRIM(:nodeName)) AND UPPER(g.nodeType) = UPPER(:nodeType) " +
           "AND g.parentGeoId = :parentGeoId")
    boolean existsByNodeTypeAndNodeNameIgnoreCaseAndParentGeoId(
            @Param("nodeType") String nodeType,
            @Param("nodeName") String nodeName,
            @Param("parentGeoId") Integer parentGeoId);

    @Query("SELECT CASE WHEN COUNT(g) > 0 THEN true ELSE false END FROM MasterGeoTree g " +
           "WHERE LOWER(TRIM(g.nodeName)) = LOWER(TRIM(:nodeName)) AND UPPER(g.nodeType) = UPPER(:nodeType) " +
           "AND g.parentGeoId IS NULL AND g.geoId != :geoId")
    boolean existsByNodeTypeAndNodeNameIgnoreCaseAndParentGeoIdIsNullAndGeoIdNot(
            @Param("nodeType") String nodeType,
            @Param("nodeName") String nodeName,
            @Param("geoId") Integer geoId);

    @Query("SELECT CASE WHEN COUNT(g) > 0 THEN true ELSE false END FROM MasterGeoTree g " +
           "WHERE LOWER(TRIM(g.nodeName)) = LOWER(TRIM(:nodeName)) AND UPPER(g.nodeType) = UPPER(:nodeType) " +
           "AND g.parentGeoId = :parentGeoId AND g.geoId != :geoId")
    boolean existsByNodeTypeAndNodeNameIgnoreCaseAndParentGeoIdAndGeoIdNot(
            @Param("nodeType") String nodeType,
            @Param("nodeName") String nodeName,
            @Param("parentGeoId") Integer parentGeoId,
            @Param("geoId") Integer geoId);
}

