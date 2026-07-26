# Punch Logic Specification
**Status:** All decisions confirmed ✅
**Purpose:** Define the exact punch-in / punch-out business rules, flags, and attendance calculation logic.  
**Backend:** `AttendanceService.java`

---

## 1. Pre-requisite — Shift Assignment
- Every employee should ideally have an active shift roster (`EmpShiftRoster`) for the punch date.
- **If no shift is found → allow punch freely.** No shift-based time validations are applied (no early/late/grace checks).
- `attendDate` on `EmpAttendDailySummary` = **Shift Start Date** (the date the shift begins, not necessarily the physical clock date for night shifts).

---

## 2. Pre-Punch Validation — Conflict Checks (before recording)

Called via `validatePunchConflicts()`. Only applies to **IN** punches.

| Priority | Check | Conflict Type | Behaviour |
|----------|-------|--------------|-----------|
| 1 | Employee has approved leave covering punch date | `APPROVED_LEAVE` | Warn user → **allow punch** → mark attendance as `requiresAction = true`, `actionType = WORKED_ON_LEAVE` |
| 2 | Punch date is a public holiday (by branch) | `HOLIDAY` | Warn user → **allow punch** → mark attendance as `requiresAction = true`, `actionType = WORKED_ON_HOLIDAY` |
| 3 | Punch date is employee's weekoff | `WEEKOFF` | Warn user → **allow punch** → mark attendance as `requiresAction = true`, `actionType = WORKED_ON_WEEKOFF` |
| — | No conflicts | `NONE` | Proceed directly — no action required |

> **OUT punches** always pass validation without checks.

> **Key change from old logic:** Leave is NO LONGER cancelled automatically. Employee worked — the company decides what to do. HR resolves it manually.

---

## 3. Shift Settings Used

From `MasterShift`:

| Field | Column | Description |
|-------|--------|-------------|
| `startTime` | `start_time` | Shift start time |
| `endTime` | `end_time` | Shift end time |
| `graceInTime` | `grace_in_time` | Late-entry threshold (punch IN after this = LATE) |
| `graceOutTime` | `grace_out_time` | Early-exit threshold (punch OUT before this = EARLY EXIT) |
| `earlyInMins` | `early_in_mins` | Minutes before `startTime` an employee is allowed to punch IN |
| `earlyOutMins` | `early_out_mins` | Minutes before `endTime` an employee is allowed to punch OUT |
| `workDurationMins` | `work_duration_mins` | Expected total work minutes |
| `breakDurationMins` | `break_duration_mins` | Break minutes (deducted from expected work) |

---

## 4. Punch Pair Selection (MOST IMPORTANT)

> For any given attendance day, an employee may punch IN and OUT multiple times.

### 4.1 Punch IN Selection
- Take the **LAST (latest) punch IN** for the day.
- Example: 4 IN punches at 08:00, 09:00, 10:00, 11:00 → use **11:00**.

### 4.2 Punch OUT Selection
- Take the **FIRST (earliest) punch OUT** for the day.
- Example: 3 OUT punches at 15:00, 16:00, 17:00 → use **15:00**.

> **Effective work window = Last IN → First OUT**

> ⚠️ **Current bug in code:** `updateDailySummary()` currently uses FIRST IN and LAST OUT. This must be flipped.

---

## 5. Punch-IN Flags

Using: `lastPunchIn` (latest IN), `shift.startTime`, `shift.graceInTime`, `shift.earlyInMins`

**Early IN window logic (Q3 — CONFIRMED):**
- If `shift.earlyInMins` is set: earliest allowed punch IN = `startTime - earlyInMins`
- If `shift.earlyInMins` is **null**: default window = **120 minutes** before `startTime`
- Punching before the allowed earliest time = **BLOCK the punch** (not recorded)

| Condition | Flag | Notes |
|-----------|------|-------|
| `lastPunchIn < allowedEarliestTime` | ❌ **BLOCKED** | Too early to punch in |
| `allowedEarliestTime <= lastPunchIn < startTime` | `EARLY_PUNCH_IN = true` | Flagged early but allowed |
| `startTime <= lastPunchIn <= graceInTime` | Normal / `LATE_ENTRY = false` | On-time |
| `lastPunchIn > graceInTime` (or `startTime` if grace null) | `LATE_ENTRY = true` | Late entry |

where: `allowedEarliestTime = startTime - (earlyInMins ?? 120)`

---

## 6. Punch-OUT Flags

Using: `firstPunchOut` (earliest OUT), `shift.endTime`, `shift.graceOutTime`, `shift.earlyOutMins`

| Condition | Flag | Notes |
|-----------|------|-------|
| `firstPunchOut < endTime - earlyOutMins` (or `< graceOutTime` if earlyOutMins null) | `EARLY_EXIT = true` | Early exit flagged |
| `endTime - earlyOutMins <= firstPunchOut <= endTime` | Normal exit (within grace/early window) | Allowed |
| `firstPunchOut > endTime` | Overtime eligible | Calculate OT minutes |

---

## 7. Action-Required Conditions

These are attendance records that need HR/admin attention. They are stored on `EmpAttendDailySummary` using new fields (see Section 13).

| Action Type | Trigger Condition | Who Resolves |
|-------------|------------------|--------------|
| `MISSED_OUT` | Has IN punch but NO OUT punch for the day | HR manually enters actual punch-out time |
| `MISSED_IN` | Has OUT punch but NO IN punch for the day | HR manually enters actual punch-in time |
| `WORKED_ON_LEAVE` | Punched IN on a day with approved leave | HR decides — keep as worked / retain leave |
| `WORKED_ON_HOLIDAY` | Punched IN on a public holiday | HR decides — mark as OT / holiday pay / comp-off |
| `WORKED_ON_WEEKOFF` | Punched IN on the employee's weekoff day | HR decides — mark as OT / comp-off |

### Resolution Flow
```
Attendance flagged as requiresAction = true
         ↓
Shown in Attendance Register → "Needs Attention" view
         ↓
HR reviews and takes action (manual correction / approval)
         ↓
Marked as isResolved = true, resolvedBy, resolvedAt recorded
         ↓
Attendance register shows corrected / final status
```

---

## 8. Total Work Minutes Calculation

```
effectiveWorkMins = duration(lastPunchIn → firstPunchOut)
                  + approvedPermissionMins
                  + approvedOnDutyMins
```

---

## 9. Attendance Status Determination

**Status priority order (top = highest priority):**

| Priority | Condition | Status |
|----------|-----------|--------|
| 1 | No IN punch at all | `ABSENT` |
| 2 | Has IN punch but NO OUT punch | `MISSED_OUT` |
| 3 | `effectiveWorkMins < expectedWorkMins / 2` | `HALF_DAY` |
| 4 | `onDutyMins > 0` | `ON_DUTY` |
| 5 | Otherwise (has IN + OUT, enough hours) | `PRESENT` |

> Note: HOLIDAY punch-ins are allowed. Status stays `PRESENT`/`HALF_DAY` based on hours worked.

### Half-Day Logic (Q4 — CONFIRMED)

Definition: Employee worked **less than half** of the total shift duration.

```
expectedWorkMins = shift.workDurationMins
                   ?? ((endTime - startTime).toMinutes() - (breakDurationMins ?? 0))

if effectiveWorkMins < expectedWorkMins / 2  → HALF_DAY
```

**Example:** Shift = 9:00–17:00 (8 hrs = 480 min). Half = 240 min. If emp worked 239 min → HALF_DAY.

### ⚠️ Current Bugs in Half-Day Logic (lines 337–344)

| # | Bug | Fix |
|---|-----|-----|
| 1 | Uses `firstIn`/`lastOut` instead of `lastIn`/`firstOut` for duration | Change punch selection (fixes automatically once Q4.1 is fixed) |
| 2 | Condition is `effectiveMins <= expectedWorkMins / 2` (includes exactly half as HALF_DAY) | Change to `< expectedWorkMins / 2` (strict less than) |
| 3 | `expectedWorkMins / 2` is **integer division** — e.g. 480/2=240 is fine, but odd numbers truncate | Cast to ensure correct division: `expectedWorkMins / 2.0` |

---

## 10. Overtime

```
if firstPunchOut > shift.endTime:
    overtimeMins = duration(shift.endTime → firstPunchOut)
```

---

## 11. Detail Status (for response DTO)

Returned in `DetailedAttendanceStatusDTO.detailStatus`:

| Value | When |
|-------|------|
| `NORMAL` | No early/late anomalies |
| `LATE_ENTRY` | Last IN > graceInTime |
| `EARLY_PUNCH_IN` | Last IN < startTime (outside earlyInMins window) |
| `EARLY_PUNCH_IN_ALLOWED` | Last IN < startTime but within earlyInMins window |
| `EARLY_PUNCH_OUT` | First OUT < endTime (outside earlyOutMins window) |
| `EARLY_PUNCH_OUT_ALLOWED` | First OUT < endTime but within earlyOutMins window |
| `EARLY_PUNCH_IN_OUT` | Both early IN and early OUT (outside window) |
| `MISSED_OUT` | Has IN, no OUT |

---

## 12. Changes Needed vs Current Code

### ❌ Fix Existing
| # | Location | Issue | Fix |
|---|----------|-------|-----|
| 1 | `updateDailySummary()` L259–264 | Uses **first IN** for work start | Change to **last IN** |
| 2 | `updateDailySummary()` L263 | Uses **last OUT** for work end | Change to **first OUT** |
| 3 | `calculateDetailedStatus()` L517 | Grace period hardcoded to 5 min | Use `shift.graceInTime` / `shift.graceOutTime` |
| 4 | `validatePunchConflicts()` L698 | Weekoff hardcoded to Sunday | Use weekoff field from shift/roster |
| 5 | `validatePunchConflicts()` leave conflict | Asks to cancel leave — wrong | Remove cancel. Allow punch + set `requiresAction` |
| 6 | Half-day condition L342 | `<= expectedWorkMins / 2` includes exact half | Change to strict `< expectedWorkMins / 2.0` |

### ✅ Add New
| # | What | Where |
|---|------|-------|
| 1 | Early IN block: reject punch before `startTime - earlyInMins` (default 120 min) | `recordPunch()` / `validateEarlyPunch()` |
| 2 | Use `earlyInMins` from shift for early punch IN flag | `calculateDetailedStatus()` |
| 3 | Use `earlyOutMins` from shift for early punch OUT flag | `calculateDetailedStatus()` |
| 4 | `LATE_ENTRY` as explicit `detailStatus` value | `calculateDetailedStatus()` |
| 5 | `requiresAction`, `actionType`, `isResolved`, `resolvedBy`, `resolvedAt` fields on `EmpAttendDailySummary` | DB migration + entity |
| 6 | Set `requiresAction = true` + `actionType` for MISSED_OUT, MISSED_IN, WORKED_ON_LEAVE, WORKED_ON_HOLIDAY, WORKED_ON_WEEKOFF | `updateDailySummary()` |
| 7 | `attendDate` = Shift Start Date (enforce this rule in `createDailySummary()`) | `createDailySummary()` |

---

## 13. New DB Fields — `EmpAttendDailySummary`

Requires a new migration file:

| Column | Type | Description |
|--------|------|-------------|
| `requires_action` | BOOLEAN DEFAULT false | Flags this record needs HR attention |
| `action_type` | VARCHAR(50) NULL | `MISSED_IN`, `MISSED_OUT`, `WORKED_ON_LEAVE`, `WORKED_ON_HOLIDAY`, `WORKED_ON_WEEKOFF` |
| `is_resolved` | BOOLEAN DEFAULT false | HR has resolved this record |
| `resolved_by` | VARCHAR(50) NULL | Employee number of resolver |
| `resolved_at` | TIMESTAMP NULL | When it was resolved |

---

## 14. Decisions Summary

| # | Question | Decision |
|---|----------|----------|
| Q1 | Weekoff / Holiday / Leave punch | ✅ **Allow punch always.** Warn user, record as `requiresAction`. HR resolves separately |
| Q2 | No shift assigned | ✅ Allow punch freely — no shift-based validation applied |
| Q3 | Early punch IN before allowed window | ✅ **BLOCK** the punch. Default window = 120 min before shift start when `earlyInMins` is null |
| Q4 | Half-day `expectedWorkMins` source | ✅ Use `workDurationMins` if set, else compute from `(endTime - startTime) - breakDurationMins`. Threshold: strictly `< half` |
| Q5 | Attendance Date | ✅ `attendDate` = **Shift Start Date** always |
| Q6 | Action-required architecture | ✅ Extend `EmpAttendDailySummary` with new fields. No temp tables, no DB triggers |
