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
}

