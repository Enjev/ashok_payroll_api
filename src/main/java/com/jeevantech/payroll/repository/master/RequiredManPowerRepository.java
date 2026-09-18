package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.RequiredManPower;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface RequiredManPowerRepository extends JpaRepository<RequiredManPower, Integer>, JpaSpecificationExecutor<RequiredManPower> {

    @Query("SELECT r FROM RequiredManPower r " +
           "LEFT JOIN FETCH r.division " +
           "LEFT JOIN FETCH r.department " +
           "LEFT JOIN FETCH r.shift " +
           "WHERE r.isActive = true")
    List<RequiredManPower> findAllActiveWithDetails();

    @Query("SELECT r FROM RequiredManPower r " +
           "LEFT JOIN FETCH r.division " +
           "LEFT JOIN FETCH r.department " +
           "LEFT JOIN FETCH r.shift " +
           "WHERE (:divisionId IS NULL OR r.division.lookupId = :divisionId) " +
           "AND (:departmentId IS NULL OR r.department.lookupId = :departmentId) " +
           "AND r.isActive = true")
    List<RequiredManPower> findByDivisionAndDepartment(
            @Param("divisionId") Integer divisionId,
            @Param("departmentId") Integer departmentId);

    @Query("SELECT COUNT(r) > 0 FROM RequiredManPower r WHERE r.division.lookupId = :divisionId " +
           "AND r.department.lookupId = :departmentId AND r.shift.shiftId = :shiftId " +
           "AND (:excludeId IS NULL OR r.id != :excludeId)")
    boolean existsByCombination(
            @Param("divisionId") Integer divisionId,
            @Param("departmentId") Integer departmentId,
            @Param("shiftId") Integer shiftId,
            @Param("excludeId") Integer excludeId);
}
