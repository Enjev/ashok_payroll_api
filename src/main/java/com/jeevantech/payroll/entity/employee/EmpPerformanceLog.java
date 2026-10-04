package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "emp_performance_logs")
@Getter
@Setter
@ToString(exclude = {"employee"})
@EqualsAndHashCode(onlyExplicitlyIncluded = true, callSuper = false)
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpPerformanceLog extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no")
    private EmpMaster employee;

    @Column(name = "manager_emp_no")
    private String managerEmpNo;

    @Column(name = "log_type", length = 50)
    private String logType; // "MERIT" or "DEMERIT"

    @Column(name = "title", columnDefinition = "TEXT")
    private String title;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "log_date")
    private LocalDate logDate;

    @Column(name = "image_url", length = 500)
    private String imageUrl;

    public LocalDateTime getCreatedAt() {
        return getCreatedDateTime();
    }

    public LocalDateTime getUpdatedAt() {
        return getUpdatedDateTime();
    }
}

