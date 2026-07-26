package com.jeevantech.payroll.repository.recruitment;

import com.jeevantech.payroll.entity.recruitment.ApplicationRemark;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface ApplicationRemarkRepository extends JpaRepository<ApplicationRemark, Long> {
    List<ApplicationRemark> findByJobApplicationId(Long applicationId);
    List<ApplicationRemark> findByJobApplicationIdOrderByCreatedDateTimeDesc(Long applicationId);
}
