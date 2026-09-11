package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.PaymentDistribution;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Set;

@Repository
public interface PaymentDistributionRepository extends JpaRepository<PaymentDistribution, Long>, JpaSpecificationExecutor<PaymentDistribution> {

    boolean existsByEmployee_EmpNoAndEarningsTypeAndEarningPeriod(String empNo, String earningsType, String earningPeriod);

    @Query("SELECT pd.employee.empNo FROM PaymentDistribution pd WHERE UPPER(pd.earningsType) = UPPER(:earningsType) AND pd.earningPeriod = :earningPeriod")
    Set<String> findDistributedEmpNos(@Param("earningsType") String earningsType, @Param("earningPeriod") String earningPeriod);

    List<PaymentDistribution> findByEarningPeriodAndEarningsType(String earningPeriod, String earningsType);
}