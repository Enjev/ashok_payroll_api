package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpEducationDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface EmpEducationDetailRepository extends JpaRepository<EmpEducationDetail, Integer> {

    List<EmpEducationDetail> findByEmployee_EmpNo(String empNo);

    void deleteByEmployee_EmpNo(String empNo);
}

