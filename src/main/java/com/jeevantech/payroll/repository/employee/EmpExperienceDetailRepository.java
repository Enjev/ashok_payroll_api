package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpExperienceDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface EmpExperienceDetailRepository extends JpaRepository<EmpExperienceDetail, Integer> {

    List<EmpExperienceDetail> findByEmployee_EmpNo(String empNo);

    void deleteByEmployee_EmpNo(String empNo);
}

