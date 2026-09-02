package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpPerformanceLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmpPerformanceLogRepository extends JpaRepository<EmpPerformanceLog, Long> {

    @Query("SELECT p FROM EmpPerformanceLog p WHERE p.managerEmpNo = :managerEmpNo " +
           "AND (:search IS NULL OR LOWER(p.employee.firstName) LIKE LOWER(CONCAT('%', :search, '%')) " +
           "OR LOWER(p.employee.empNo) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<EmpPerformanceLog> findByManagerEmpNoAndSearch(@Param("managerEmpNo") String managerEmpNo, 
                                                        @Param("search") String search, 
                                                        Pageable pageable);

    @Query("SELECT p FROM EmpPerformanceLog p WHERE " +
           "(:search IS NULL OR LOWER(p.employee.firstName) LIKE LOWER(CONCAT('%', :search, '%')) " +
           "OR LOWER(p.employee.empNo) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<EmpPerformanceLog> findAllWithSearch(@Param("search") String search, 
                                              Pageable pageable);
}
