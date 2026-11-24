package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpElOpening;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EmpElOpeningRepository extends JpaRepository<EmpElOpening, Long> {
    Optional<EmpElOpening> findByEmployee_EmpNo(String empNo);
    List<EmpElOpening> findByEmployee_EmpNoIn(Collection<String> empNos);
}
