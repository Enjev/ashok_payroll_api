package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "master_permission_settings",
       indexes = {
           @Index(name = "idx_perm_setting_salary_cat", columnList = "salary_category_id")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MasterPermissionSetting extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @OneToOne
    @JoinColumn(name = "salary_category_id", nullable = false, unique = true)
    private MasterSalaryCategory salaryCategory;

    @Column(name = "is_permission_allowed", nullable = false)
    @Builder.Default
    private Boolean isPermissionAllowed = false;

    /**
     * Total work hours allowed for permission in a month.
     * Null or 0 if not allowed.
     */
    @Column(name = "total_hours")
    private Integer totalHours;

    /**
     * Number of slots the total hours can be split into.
     */
    @Column(name = "slots")
    private Integer slots;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;
}
