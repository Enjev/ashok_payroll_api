-- Master Data Tables

-- MASTER_COMMON_LOOKUP: Universal lookup table for categories
CREATE TABLE master_common_lookup (
    lookup_id SERIAL PRIMARY KEY,
    category_code VARCHAR(50) NOT NULL,
    lookup_value VARCHAR(255) NOT NULL,
    is_active BOOLEAN DEFAULT TRUE NOT NULL,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_common_lookup_category ON master_common_lookup(category_code);
CREATE INDEX idx_common_lookup_active ON master_common_lookup(is_active);

-- MASTER_GEO_TREE: Geographical hierarchy (Country → State → District)
CREATE TABLE master_geo_tree (
    geo_id SERIAL PRIMARY KEY,
    parent_geo_id INTEGER REFERENCES master_geo_tree(geo_id),
    node_name VARCHAR(255) NOT NULL,
    node_type VARCHAR(50) NOT NULL CHECK (node_type IN ('COUNTRY', 'STATE', 'DISTRICT')),
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_geo_tree_parent ON master_geo_tree(parent_geo_id);
CREATE INDEX idx_geo_tree_type ON master_geo_tree(node_type);

-- MASTER_EDU_TREE: Hierarchical education institutions (Universities → Colleges)
CREATE TABLE master_edu_tree (
    edu_node_id SERIAL PRIMARY KEY,
    parent_node_id INTEGER REFERENCES master_edu_tree(edu_node_id),
    node_name VARCHAR(255) NOT NULL,
    node_type VARCHAR(50) NOT NULL CHECK (node_type IN ('UNIVERSITY', 'INSTITUTION')),
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_edu_tree_parent ON master_edu_tree(parent_node_id);
CREATE INDEX idx_edu_tree_type ON master_edu_tree(node_type);

-- MASTER_FIN_REGISTRY: Bank branch details with IFSC codes
-- Supports parent-child hierarchy: Bank (parent with NULL branch) → Branches (children)
CREATE TABLE master_fin_registry (
    registry_id SERIAL PRIMARY KEY,
    bank_name VARCHAR(255) NOT NULL,
    branch_name VARCHAR(255),  -- Nullable to support bank-only parent entries
    ifsc_code VARCHAR(11) UNIQUE,  -- Nullable for parent entries
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_fin_registry_ifsc ON master_fin_registry(ifsc_code);
CREATE INDEX idx_fin_registry_bank ON master_fin_registry(bank_name);

