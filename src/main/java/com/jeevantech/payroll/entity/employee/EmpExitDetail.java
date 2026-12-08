package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

@Entity
@Table(name = "emp_exit_detail")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpExitDetail extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false)
    private EmpMaster employee;

    @Column(name = "last_working_day", nullable = false)
    private LocalDate lastWorkingDay;

    @Column(name = "reason_for_exit", nullable = false, length = 255)
    private String reasonForExit;

    @Column(name = "other_reason", length = 255)
    private String otherReason;

    @Column(name = "personal_email_address", length = 100)
    private String personalEmailAddress;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "resignation_letter_path", length = 500)
    private String resignationLetterPath;

    @Column(name = "status", length = 20)
    private String status;

    @Column(name = "approver_emp_no", length = 10)
    private String approverEmpNo;

    @Column(name = "decided_by_support", length = 200)
    private String decidedBySupport;

    @Column(name = "approver_remarks", columnDefinition = "TEXT")
    private String approverRemarks;

    @Column(name = "approval_date")
    private LocalDate approvalDate;
}
