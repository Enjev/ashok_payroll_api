package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.PunchOverwriteAudit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PunchOverwriteAuditRepository extends JpaRepository<PunchOverwriteAudit, Long> {
}
