package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

@Entity
@Table(name = "master_holiday",
       indexes = {
           @Index(name = "idx_holiday_branch", columnList = "branch_id"),
           @Index(name = "idx_holiday_date", columnList = "holiday_date"),
           @Index(name = "idx_holiday_active", columnList = "is_active")
       },
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_holiday_branch_date", columnNames = {"branch_id", "holiday_date"})
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MasterHoliday extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "holiday_id")
    private Integer holidayId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id", nullable = false)
    private MasterBranch branch;

    @Column(name = "holiday_date", nullable = false)
    private LocalDate holidayDate;

    @Column(name = "holiday_name", nullable = false, length = 100)
    private String holidayName;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    /**
     * Indicates if this is a restricted holiday.
     * Restricted holidays are optional - employees can choose to work and 
     * use the "Restricted Holiday" leave type on another day instead.
     */
    @Column(name = "is_restricted_holiday", nullable = false)
    @Builder.Default
    private Boolean isRestrictedHoliday = false;
}

