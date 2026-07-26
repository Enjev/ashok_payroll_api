package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.RequiredManPower;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

@Repository
public interface RequiredManPowerRepository extends JpaRepository<RequiredManPower, Integer>, JpaSpecificationExecutor<RequiredManPower> {
}
