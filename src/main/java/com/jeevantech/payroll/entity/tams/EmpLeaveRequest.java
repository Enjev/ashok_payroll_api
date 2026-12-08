package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterLeaveType;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Unified Leave Request Entity - Market Standard Single Table Approach
 * 
 * This follows the industry-standard pattern used by popular HRMS systems like
 * BambooHR, Workday, Zoho People, and greytHR where each leave request is a 
 * single record with from/to dates.
 */
@Entity
@Table(name = "emp_leave_request",
       indexes = {
           @Index(name = "idx_leave_req_emp", columnList = "emp_no"),
           @Index(name = "idx_leave_req_approver", columnList = "approver_emp_no"),
           @Index(name = "idx_leave_req_status", columnList = "status"),
           @Index(name = "idx_leave_req_dates", columnList = "from_date, to_date"),
           @Index(name = "idx_leave_req_type", columnList = "leave_type_id")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpLeaveRequest extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "leave_request_id")
    private Long leaveRequestId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false)
    private EmpMaster employee;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "leave_type_id", nullable = false)
    private MasterLeaveType leaveType;

    @Column(name = "from_date", nullable = false)
    private LocalDate fromDate;

    @Column(name = "to_date", nullable = false)
    private LocalDate toDate;

    /**
     * Day portion for the FROM date
     * FULL - Full day leave
     * FIRST_HALF - Morning half (typically 9 AM - 1 PM)
     * SECOND_HALF - Afternoon half (typically 2 PM - 6 PM)
     */
    @Column(name = "from_day_portion", nullable = false, length = 20)
    @Builder.Default
    private String fromDayPortion = "FULL";

    /**
     * Day portion for the TO date (relevant when from_date != to_date)
     * FULL - Full day leave
     * FIRST_HALF - Morning half only on last day
     * SECOND_HALF - Afternoon half only on last day
     */
    @Column(name = "to_day_portion", nullable = false, length = 20)
    @Builder.Default
    private String toDayPortion = "FULL";

    /**
     * Total number of leave days (calculated based on dates and day portions)
     * Supports half-day granularity (0.5 increments)
     */
    @Column(name = "number_of_days", precision = 5, scale = 1, nullable = false)
    private BigDecimal numberOfDays;

    @Column(name = "reason", columnDefinition = "TEXT")
    private String reason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approver_emp_no")
    private EmpMaster approver;

    @Column(name = "decided_by_support", length = 200)
    private String decidedBySupport;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    /**
     * Leave request status
     * PENDING - Awaiting approval
     * APPROVED - Approved by manager
     * REJECTED - Rejected by manager
     * CANCELLED - Cancelled by employee
     */
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private String status = "PENDING";

    @Column(name = "approver_comments", columnDefinition = "TEXT")
    private String approverComments;

    /**
     * Alternate contact person during leave period
     */
    /**
     * Alternate contact person during leave period
     */
    @Column(name = "alternate_contact_name", length = 100)
    private String alternateContactName;

    /**
     * Document attachment path (for medical certificates, etc.)
     */
    @Column(name = "attachment_path", length = 500)
    private String attachmentPath;

    /**
     * Calculate number of days based on from/to dates and day portions
     * This method should be called before saving to ensure consistency
     */
    @PrePersist
    @PreUpdate
    public void calculateNumberOfDays() {
        if (fromDate != null && toDate != null && numberOfDays == null) {
            long daysBetween = java.time.temporal.ChronoUnit.DAYS.between(fromDate, toDate) + 1;
            BigDecimal total = BigDecimal.valueOf(daysBetween);
            
            // Adjust for half days
            if (!"FULL".equals(fromDayPortion)) {
                total = total.subtract(new BigDecimal("0.5"));
            }
            if (!fromDate.equals(toDate) && !"FULL".equals(toDayPortion)) {
                total = total.subtract(new BigDecimal("0.5"));
            }
            
            this.numberOfDays = total;
        }
    }
}

