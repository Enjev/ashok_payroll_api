-- V2_127 — Task Management (cleaning / gardening / maintenance work done alongside machine work).
--
-- Adds:
--   * master_task                       task type master (name + min/max persons)
--   * emp_task_assignment               one assignment = one date, several tasks, one team
--   * emp_task_assignment_tasks         tasks picked for the assignment (multi select)
--   * emp_task_assignment_machines      optional machines the work is done on (multi select)
--   * emp_task_assignment_members       team members with their individual rating / shift hours
--   * TASK_MANAGEMENT (VIEW_ALL, VIEW_OWN) and TASK_ASSIGNMENT (CREATE, UPDATE, DELETE) permissions,
--     granted to SUPER_ADMIN / HR_ADMIN and mirrored from the WORK_MANAGEMENT / MACHINE_ASSIGNMENT
--     grants so existing supervisors can use the new tab straight away.

CREATE TABLE master_task (
    task_id           SERIAL PRIMARY KEY,
    task_name         VARCHAR(100) NOT NULL,
    min_persons       INTEGER      NOT NULL DEFAULT 1,
    max_persons       INTEGER      NOT NULL DEFAULT 1,
    is_active         INTEGER      NOT NULL DEFAULT 1,
    created_by        VARCHAR(100),
    created_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_by        VARCHAR(100),
    updated_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_master_task_persons CHECK (min_persons >= 1 AND max_persons >= min_persons)
);
CREATE UNIQUE INDEX uq_master_task_name ON master_task (LOWER(task_name));

CREATE TABLE emp_task_assignment (
    id                BIGSERIAL PRIMARY KEY,
    assignment_date   DATE         NOT NULL,
    division_id       BIGINT,
    department_id     BIGINT,
    estimated_hours   NUMERIC(5,2) NOT NULL,
    start_time        TIME         NOT NULL,
    end_time          TIME         NOT NULL,
    worked_hours      NUMERIC(5,2) NOT NULL,
    team_rating       NUMERIC(3,1),
    remarks           VARCHAR(500),
    status            VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_by        VARCHAR(100),
    created_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_by        VARCHAR(100),
    updated_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_task_assign_div  FOREIGN KEY (division_id)   REFERENCES master_common_lookup (lookup_id),
    CONSTRAINT fk_task_assign_dept FOREIGN KEY (department_id) REFERENCES master_common_lookup (lookup_id),
    CONSTRAINT chk_task_assign_rating CHECK (team_rating IS NULL OR (team_rating >= 0 AND team_rating <= 10))
);
CREATE INDEX idx_task_assign_date ON emp_task_assignment (assignment_date);

CREATE TABLE emp_task_assignment_tasks (
    assignment_id BIGINT  NOT NULL,
    task_id       INTEGER NOT NULL,
    PRIMARY KEY (assignment_id, task_id),
    CONSTRAINT fk_task_assign_tasks_a FOREIGN KEY (assignment_id) REFERENCES emp_task_assignment (id) ON DELETE CASCADE,
    CONSTRAINT fk_task_assign_tasks_t FOREIGN KEY (task_id)       REFERENCES master_task (task_id)
);

CREATE TABLE emp_task_assignment_machines (
    assignment_id BIGINT  NOT NULL,
    machine_id    INTEGER NOT NULL,
    PRIMARY KEY (assignment_id, machine_id),
    CONSTRAINT fk_task_assign_mach_a FOREIGN KEY (assignment_id) REFERENCES emp_task_assignment (id) ON DELETE CASCADE,
    CONSTRAINT fk_task_assign_mach_m FOREIGN KEY (machine_id)    REFERENCES master_machine (machine_id)
);

CREATE TABLE emp_task_assignment_members (
    assignment_id        BIGINT      NOT NULL,
    emp_no               VARCHAR(50) NOT NULL,
    rating               NUMERIC(3,1),
    shift_working_hours  NUMERIC(5,2),
    PRIMARY KEY (assignment_id, emp_no),
    CONSTRAINT fk_task_assign_mem_a FOREIGN KEY (assignment_id) REFERENCES emp_task_assignment (id) ON DELETE CASCADE,
    CONSTRAINT chk_task_assign_mem_rating CHECK (rating IS NULL OR (rating >= 0 AND rating <= 10))
);
CREATE INDEX idx_task_assign_mem_emp ON emp_task_assignment_members (emp_no);

-- ───────────────────────────── permissions (idempotent; pattern of V2_117) ─────────────────────────────

SELECT setval(pg_get_serial_sequence('auth_entity', 'entity_id'),
    GREATEST(COALESCE((SELECT MAX(entity_id) FROM auth_entity), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_operation', 'auth_operation_id'),
    GREATEST(COALESCE((SELECT MAX(auth_operation_id) FROM auth_operation), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_entity_operation', 'entity_operation_id'),
    GREATEST(COALESCE((SELECT MAX(entity_operation_id) FROM auth_entity_operation), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_role_entity_operation', 'reo_id'),
    GREATEST(COALESCE((SELECT MAX(reo_id) FROM auth_role_entity_operation), 0), 1), true);

INSERT INTO auth_entity (entity_code, entity_name, is_active, created_date_time)
SELECT v.code, v.name, true, CURRENT_TIMESTAMP
FROM (VALUES ('TASK_MANAGEMENT', 'Task Management'), ('TASK_ASSIGNMENT', 'Task Assignment')) v(code, name)
WHERE NOT EXISTS (SELECT 1 FROM auth_entity e WHERE e.entity_code = v.code);

INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT v.op_name, true
FROM (VALUES ('VIEW_ALL'), ('VIEW_OWN'), ('CREATE'), ('UPDATE'), ('DELETE')) v(op_name)
WHERE NOT EXISTS (SELECT 1 FROM auth_operation o WHERE o.auth_operation_name = v.op_name);

INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time, created_by)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP, 'SYSTEM'
FROM (VALUES ('TASK_MANAGEMENT', 'VIEW_ALL'), ('TASK_MANAGEMENT', 'VIEW_OWN'),
             ('TASK_ASSIGNMENT', 'CREATE'),   ('TASK_ASSIGNMENT', 'UPDATE'), ('TASK_ASSIGNMENT', 'DELETE')) v(entity_code, op_name)
JOIN auth_entity e ON e.entity_code = v.entity_code
JOIN LATERAL (
    SELECT ao.auth_operation_id FROM auth_operation ao
    WHERE ao.auth_operation_name = v.op_name ORDER BY ao.auth_operation_id LIMIT 1
) o ON true
WHERE NOT EXISTS (
    SELECT 1 FROM auth_entity_operation eo
    WHERE eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id
);

-- SUPER_ADMIN / HR_ADMIN: everything new
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT r.role_id, eo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role r
JOIN auth_entity e ON e.entity_code IN ('TASK_MANAGEMENT', 'TASK_ASSIGNMENT')
JOIN auth_entity_operation eo ON eo.entity_id = e.entity_id
WHERE r.role_code IN ('SUPER_ADMIN', 'HR_ADMIN')
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

-- Mirror existing grants: WORK_MANAGEMENT:<op> -> TASK_MANAGEMENT:<op>, MACHINE_ASSIGNMENT:<op> -> TASK_ASSIGNMENT:<op>
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT DISTINCT reo.role_id, neo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role_entity_operation reo
JOIN auth_entity_operation oeo ON oeo.entity_operation_id = reo.entity_operation_id
JOIN auth_entity oe ON oe.entity_id = oeo.entity_id
JOIN auth_operation oo ON oo.auth_operation_id = oeo.auth_operation_id
JOIN (VALUES ('WORK_MANAGEMENT', 'TASK_MANAGEMENT'), ('MACHINE_ASSIGNMENT', 'TASK_ASSIGNMENT')) m(old_code, new_code)
     ON m.old_code = oe.entity_code
JOIN auth_entity ne ON ne.entity_code = m.new_code
JOIN auth_entity_operation neo ON neo.entity_id = ne.entity_id
JOIN auth_operation no_ ON no_.auth_operation_id = neo.auth_operation_id
                       AND no_.auth_operation_name = oo.auth_operation_name
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;
