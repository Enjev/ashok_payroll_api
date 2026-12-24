package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.DeviceRejectedLine;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DeviceRejectedLineRepository extends JpaRepository<DeviceRejectedLine, Long> {

    @Query("SELECT l FROM DeviceRejectedLine l JOIN FETCH l.device WHERE l.dismissed = FALSE ORDER BY l.lineId DESC")
    List<DeviceRejectedLine> findOpen(Pageable pageable);

    long countByDismissedFalse();

    @Modifying
    @Query("UPDATE DeviceRejectedLine l SET l.dismissed = TRUE WHERE l.lineId = :id AND l.dismissed = FALSE")
    int dismiss(@Param("id") Long id);
}
