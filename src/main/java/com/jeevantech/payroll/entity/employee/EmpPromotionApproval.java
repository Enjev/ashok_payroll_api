package com.jeevantech.payroll.entity.employee;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** One row of the promotion approval trail (see migration V2_145). */
@Entity
@Table(name = "emp_promotion_approval")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpPromotionApproval {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "promotion_id", nullable = false)
    private Integer promotionId;

    /** SUPERVISOR (creation), HOD, GM or MD. */
    @Column(name = "stage", nullable = false, length = 20)
    private String stage;

    /** SUBMITTED, APPROVED or REJECTED. */
    @Column(name = "decision", nullable = false, length = 20)
    private String decision;

    @Column(name = "decided_by", nullable = false, length = 100)
    private String decidedBy;

    @Column(name = "decided_at", nullable = false)
    private LocalDateTime decidedAt;

    @Column(name = "remarks", length = 500)
    private String remarks;
}
