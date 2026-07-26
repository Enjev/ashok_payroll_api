package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "master_geo_tree",
       indexes = {
           @Index(name = "idx_geo_tree_parent", columnList = "parent_geo_id"),
           @Index(name = "idx_geo_tree_type", columnList = "node_type")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MasterGeoTree extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "geo_id")
    private Integer geoId;

    @Column(name = "parent_geo_id")
    private Integer parentGeoId;

    @Column(name = "node_name", nullable = false)
    private String nodeName;

    @Column(name = "node_type", nullable = false, length = 50)
    private String nodeType; // COUNTRY, STATE, DISTRICT

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_geo_id", insertable = false, updatable = false)
    private MasterGeoTree parentNode;
}

