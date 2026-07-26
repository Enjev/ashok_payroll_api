package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpFamilyDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface EmpFamilyDetailRepository extends JpaRepository<EmpFamilyDetail, Integer> {

    List<EmpFamilyDetail> findByEmployee_EmpNo(String empNo);

    void deleteByEmployee_EmpNo(String empNo);
}

