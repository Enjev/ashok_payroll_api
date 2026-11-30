package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendRawPunch;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PostRemove;
import jakarta.persistence.PostUpdate;
import jakarta.persistence.PreRemove;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * The single choke point for attendance writes.
 *
 * <p>Registered on {@link EmpAttendDailySummary} and {@link EmpAttendRawPunch}, so it sees every
 * write however it got there: the manual-entry screen, correction approval, overtime, leave sync,
 * import, the device feed, repair jobs. Hand-placing a check in each of those is how a path gets
 * forgotten; a listener on the entity cannot be bypassed by a new caller.</p>
 *
 * <ul>
 *   <li><b>Before</b> a write: refuse if the employee's month is locked (finalized or in payroll).</li>
 *   <li><b>After</b> a write: flag the month's summary stale and queue a re-aggregation.</li>
 * </ul>
 *
 * <p>JPA instantiates listeners itself, so the Spring services are reached through a static holder
 * that {@link Wiring} fills at startup. Without Spring (a plain unit test) the holder is empty and
 * the listener does nothing.</p>
 */
public class AttendanceWriteListener {

    private static volatile AttendanceLockService lockService;
    private static volatile AttendanceChangeTracker changeTracker;

    @Component
    public static class Wiring {
        public Wiring(AttendanceLockService lock, AttendanceChangeTracker tracker) {
            lockService = lock;
            changeTracker = tracker;
        }
    }

    // ── before: refuse ───────────────────────────────────────────────────────

    @PrePersist @PreUpdate @PreRemove
    public void beforeWrite(Object entity) {
        AttendanceLockService lock = lockService;
        if (lock == null) return;
        String empNo = empNoOf(entity);
        LocalDate date = dateOf(entity);
        if (empNo != null && date != null) lock.assertEditable(empNo, date);
    }

    // ── after: flag stale ────────────────────────────────────────────────────

    @PostPersist @PostUpdate @PostRemove
    public void afterWrite(Object entity) {
        AttendanceChangeTracker tracker = changeTracker;
        if (tracker == null) return;
        String empNo = empNoOf(entity);
        LocalDate date = dateOf(entity);
        if (empNo != null && date != null) tracker.markChanged(empNo, date);
    }

    private static String empNoOf(Object e) {
        if (e instanceof EmpAttendDailySummary d) return d.getEmployee() != null ? d.getEmployee().getEmpNo() : null;
        if (e instanceof EmpAttendRawPunch p)     return p.getEmployee() != null ? p.getEmployee().getEmpNo() : null;
        return null;
    }

    private static LocalDate dateOf(Object e) {
        if (e instanceof EmpAttendDailySummary d) return d.getAttendDate();
        if (e instanceof EmpAttendRawPunch p)     return p.getPunchTime() != null ? p.getPunchTime().toLocalDate() : null;
        return null;
    }
}
