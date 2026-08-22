package com.jeevantech.payroll.entity.employee;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Latest generated personal-file report PDF for one (employee, language) pair.
 * Overwritten on regenerate — see PersonalFileReportService. Not an audit trail;
 * only the most recently generated copy is ever kept.
 */
@Entity
@Table(name = "emp_personal_file_report",
        uniqueConstraints = @UniqueConstraint(columnNames = {"emp_no", "lang"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpPersonalFileReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no", nullable = false)
    private EmpMaster employee;

    @Column(name = "lang", nullable = false, length = 5)
    private String lang;

    @Column(name = "storage_key", nullable = false, length = 500)
    private String storageKey;

    @Column(name = "generated_at", nullable = false)
    @Builder.Default
    private LocalDateTime generatedAt = LocalDateTime.now();

    @Column(name = "generated_by", length = 20)
    private String generatedBy;
}
