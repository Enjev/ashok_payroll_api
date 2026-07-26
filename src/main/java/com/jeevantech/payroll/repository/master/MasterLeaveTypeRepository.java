package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterLeaveType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface MasterLeaveTypeRepository extends JpaRepository<MasterLeaveType, Integer> {

    Optional<MasterLeaveType> findByLeaveCode(String leaveCode);

    boolean existsByLeaveCode(String leaveCode);

    List<MasterLeaveType> findByIsActiveTrue();

    List<MasterLeaveType> findByIsPaidTrue();

    List<MasterLeaveType> findByLeaveNameContainingIgnoreCase(String leaveName);

    @Query("SELECT l FROM MasterLeaveType l WHERE " +
           "(CAST(:search AS text) IS NULL OR LOWER(l.leaveCode) LIKE LOWER(CONCAT('%', CAST(:search AS text), '%')) OR LOWER(l.leaveName) LIKE LOWER(CONCAT('%', CAST(:search AS text), '%'))) AND " +
           "(:isActive IS NULL OR l.isActive = :isActive)")
    List<MasterLeaveType> searchLeaveTypes(@Param("search") String search, @Param("isActive") Boolean isActive);
}

