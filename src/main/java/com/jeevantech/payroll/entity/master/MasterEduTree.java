package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "master_edu_tree",
       indexes = {
           @Index(name = "idx_edu_tree_parent", columnList = "parent_node_id"),
           @Index(name = "idx_edu_tree_type", columnList = "node_type")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MasterEduTree extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "edu_node_id")
    private Integer eduNodeId;

    @Column(name = "parent_node_id")
    private Integer parentNodeId;

    @Column(name = "node_name", nullable = false)
    private String nodeName;

    @Column(name = "node_type", nullable = false, length = 50)
    private String nodeType; // UNIVERSITY, INSTITUTION

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_node_id", insertable = false, updatable = false)
    private MasterEduTree parentNode;
}

