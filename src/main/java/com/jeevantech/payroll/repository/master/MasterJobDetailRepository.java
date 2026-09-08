package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterJobDetail;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MasterJobDetailRepository extends JpaRepository<MasterJobDetail, Integer> {
    
    @Query("SELECT j FROM MasterJobDetail j WHERE LOWER(j.jobDetailName) LIKE LOWER(CONCAT('%', :searchTerm, '%'))")
    Page<MasterJobDetail> search(@Param("searchTerm") String searchTerm, Pageable pageable);

    List<MasterJobDetail> findByIsActive(Integer isActive);

    boolean existsByJobDetailNameIgnoreCase(String jobDetailName);

    boolean existsByJobDetailNameIgnoreCaseAndJobDetailIdNot(String jobDetailName, Integer jobDetailId);
}
