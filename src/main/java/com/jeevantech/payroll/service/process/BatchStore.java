package com.jeevantech.payroll.service.process;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Persistence for batches, their members, manual-step confirmations and the event log.
 * Plain JDBC: these tables are small, written in short transactions, and read in bulk by the
 * readiness checks, so there is nothing for an entity graph to add.
 */
@Repository
@RequiredArgsConstructor
public class BatchStore {

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;

    public record Batch(long id, String payMonth, String name, String scopeType, String scopeDesc,
                        String status, Long payrollRunId, String createdBy, LocalDateTime createdAt,
                        String closedBy, LocalDateTime closedAt) {}

    public record Member(String empNo, String state, String holdReason, String heldBy, LocalDateTime heldAt) {}

    public record StepRecord(String stepKey, String status, String remark, String completedBy, LocalDateTime completedAt) {}

    public record Event(String stepKey, String action, String detail, String actor, LocalDateTime at) {}

    private static LocalDateTime ts(java.sql.Timestamp t) { return t == null ? null : t.toLocalDateTime(); }

    // ── batches ──────────────────────────────────────────────────────────────

    public long insertBatch(String payMonth, String name, String scopeType, String scopeDesc, String actor) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        SqlParameterSource p = new MapSqlParameterSource()
                .addValue("m", payMonth).addValue("n", name).addValue("t", scopeType)
                .addValue("d", scopeDesc).addValue("a", actor);
        named.update("INSERT INTO payroll_batch (pay_month, name, scope_type, scope_desc, created_by, updated_by) "
                   + "VALUES (:m, :n, :t, :d, :a, :a)", p, keys, new String[]{"id"});
        return ((Number) keys.getKeys().get("id")).longValue();
    }

    private static Batch mapBatch(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        long runId = rs.getLong("payroll_run_id");
        Long run = rs.wasNull() ? null : runId;
        return new Batch(rs.getLong("id"), rs.getString("pay_month"), rs.getString("name"),
                rs.getString("scope_type"), rs.getString("scope_desc"), rs.getString("status"), run,
                rs.getString("created_by"), ts(rs.getTimestamp("created_date_time")),
                rs.getString("closed_by"), ts(rs.getTimestamp("closed_at")));
    }

    public Optional<Batch> findBatch(long id) {
        return jdbc.query("SELECT * FROM payroll_batch WHERE id = ?", BatchStore::mapBatch, id).stream().findFirst();
    }

    /** Locks the row for the rest of the transaction — step actions on one batch run one at a time. */
    public Optional<Batch> lockBatch(long id) {
        return jdbc.query("SELECT * FROM payroll_batch WHERE id = ? FOR UPDATE", BatchStore::mapBatch, id)
                .stream().findFirst();
    }

    public List<Batch> listBatches(String payMonth) {
        return jdbc.query("SELECT * FROM payroll_batch WHERE pay_month = ? AND status <> 'CANCELLED' ORDER BY id",
                BatchStore::mapBatch, payMonth);
    }

    public void setStatus(long id, String status, String actor) {
        jdbc.update("UPDATE payroll_batch SET status = ?, updated_by = ?, updated_date_time = now() WHERE id = ?",
                status, actor, id);
    }

    public void setRun(long id, Long runId, String status, String actor) {
        jdbc.update("UPDATE payroll_batch SET payroll_run_id = ?, status = ?, updated_by = ?, updated_date_time = now() "
                  + "WHERE id = ?", runId, status, actor, id);
    }

    public void close(long id, String actor) {
        jdbc.update("UPDATE payroll_batch SET status = 'CLOSED', closed_by = ?, closed_at = now(), "
                  + "updated_by = ?, updated_date_time = now() WHERE id = ?", actor, actor, id);
    }

    // ── members ──────────────────────────────────────────────────────────────

    /**
     * Adds employees as live members. The unique index allows one live batch per employee per month,
     * so an employee already in another batch is skipped, not added twice.
     *
     * @return the employees that could not be added because they are already in a live batch
     */
    public List<String> addMembers(long batchId, String payMonth, Collection<String> empNos, String actor) {
        java.util.ArrayList<String> clashed = new java.util.ArrayList<>();
        for (String empNo : empNos) {
            // A unique violation would abort the whole PostgreSQL transaction, so every statement here
            // is written to never raise one: ON CONFLICT DO NOTHING, then look at what happened.
            //
            // Re-adding someone previously held back / released from THIS batch brings them back in
            // (unless they have meanwhile gone live in another batch, which the guarded UPDATE skips).
            int revived = jdbc.update("UPDATE payroll_batch_member m SET state = 'IN', hold_reason = NULL, "
                    + "held_by = NULL, held_at = NULL, updated_by = ?, updated_date_time = now() "
                    + "WHERE m.batch_id = ? AND m.emp_no = ? AND m.state <> 'IN' "
                    + "AND NOT EXISTS (SELECT 1 FROM payroll_batch_member o WHERE o.pay_month = m.pay_month "
                    + "AND o.emp_no = m.emp_no AND o.state = 'IN')", actor, batchId, empNo);
            if (revived > 0) continue;
            int inserted = jdbc.update("INSERT INTO payroll_batch_member (batch_id, pay_month, emp_no, created_by, updated_by) "
                    + "VALUES (?, ?, ?, ?, ?) ON CONFLICT DO NOTHING", batchId, payMonth, empNo, actor, actor);
            if (inserted == 0) {
                Boolean alreadyHere = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM payroll_batch_member "
                        + "WHERE batch_id = ? AND emp_no = ? AND state = 'IN')", Boolean.class, batchId, empNo);
                if (!Boolean.TRUE.equals(alreadyHere)) clashed.add(empNo);
            }
        }
        return clashed;
    }

    public List<Member> members(long batchId) {
        return jdbc.query("SELECT emp_no, state, hold_reason, held_by, held_at FROM payroll_batch_member "
                        + "WHERE batch_id = ? ORDER BY emp_no",
                (rs, i) -> new Member(rs.getString("emp_no"), rs.getString("state"), rs.getString("hold_reason"),
                        rs.getString("held_by"), ts(rs.getTimestamp("held_at"))), batchId);
    }

    public List<String> liveMemberEmpNos(long batchId) {
        return jdbc.queryForList("SELECT emp_no FROM payroll_batch_member WHERE batch_id = ? AND state = 'IN' "
                + "ORDER BY emp_no", String.class, batchId);
    }

    public void hold(long batchId, String empNo, String reason, String actor) {
        jdbc.update("UPDATE payroll_batch_member SET state = 'HELD', hold_reason = ?, held_by = ?, held_at = now(), "
                  + "updated_by = ?, updated_date_time = now() WHERE batch_id = ? AND emp_no = ? AND state = 'IN'",
                reason, actor, actor, batchId, empNo);
    }

    /** Frees every live member (used when a batch is cancelled) so they can be put in another batch. */
    public void releaseAll(long batchId, String actor) {
        jdbc.update("UPDATE payroll_batch_member SET state = 'RELEASED', updated_by = ?, updated_date_time = now() "
                  + "WHERE batch_id = ? AND state = 'IN'", actor, batchId);
    }

    /** Employees of the month who are in a live batch, with the batch they are in. */
    public Map<String, Long> liveBatchOf(String payMonth, Collection<String> empNos) {
        Map<String, Long> out = new LinkedHashMap<>();
        if (empNos.isEmpty()) return out;
        named.query("SELECT emp_no, batch_id FROM payroll_batch_member WHERE pay_month = :m AND state = 'IN' "
                  + "AND emp_no IN (:e)", new MapSqlParameterSource("m", payMonth).addValue("e", empNos),
                rs -> { out.put(rs.getString("emp_no"), rs.getLong("batch_id")); });
        return out;
    }

    // ── manual steps ─────────────────────────────────────────────────────────

    public Map<String, StepRecord> stepRecords(long batchId) {
        Map<String, StepRecord> out = new LinkedHashMap<>();
        jdbc.query("SELECT step_key, status, remark, completed_by, completed_at FROM payroll_batch_step WHERE batch_id = ?",
                rs -> { out.put(rs.getString("step_key"), new StepRecord(rs.getString("step_key"), rs.getString("status"),
                        rs.getString("remark"), rs.getString("completed_by"), ts(rs.getTimestamp("completed_at")))); },
                batchId);
        return out;
    }

    public void saveStepRecord(long batchId, String stepKey, String status, String remark, String actor) {
        jdbc.update("INSERT INTO payroll_batch_step (batch_id, step_key, status, remark, completed_by, completed_at) "
                  + "VALUES (?, ?, ?, ?, ?, now()) "
                  + "ON CONFLICT (batch_id, step_key) DO UPDATE SET status = EXCLUDED.status, remark = EXCLUDED.remark, "
                  + "completed_by = EXCLUDED.completed_by, completed_at = now()",
                batchId, stepKey, status, remark, actor);
    }

    public void deleteStepRecord(long batchId, String stepKey) {
        jdbc.update("DELETE FROM payroll_batch_step WHERE batch_id = ? AND step_key = ?", batchId, stepKey);
    }

    // ── events ───────────────────────────────────────────────────────────────

    public void event(long batchId, String stepKey, String action, String detail, String actor) {
        jdbc.update("INSERT INTO payroll_batch_event (batch_id, step_key, action, detail, actor, created_at) "
                  + "VALUES (?, ?, ?, ?, ?, ?)", batchId, stepKey, action, detail, actor, Timestamp.valueOf(LocalDateTime.now()));
    }

    public List<Event> events(long batchId) {
        return jdbc.query("SELECT step_key, action, detail, actor, created_at FROM payroll_batch_event "
                        + "WHERE batch_id = ? ORDER BY id DESC LIMIT 200",
                (rs, i) -> new Event(rs.getString("step_key"), rs.getString("action"), rs.getString("detail"),
                        rs.getString("actor"), ts(rs.getTimestamp("created_at"))), batchId);
    }
}
