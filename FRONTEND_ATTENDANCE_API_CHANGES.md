# Frontend Technical Handoff — Attendance Punch & Register Changes

**Version:** Backend v1.099  
**Base URL:** `/api/v1/attendance`  
**Auth:** Bearer token required on all endpoints

---

## Overview of What Changed

The punch-in/out flow has been redesigned. Key changes the frontend must handle:

1. **Punch validation no longer blocks on conflicts** — conflicts (leave/holiday/weekoff) return `valid: true` with a warning
2. **Leave is never cancelled automatically** — HR resolves conflicts separately
3. **Confirm punch carries `requiresAction` + `actionType`** — passed from validate → confirm
4. **Attendance Register** gets 3 new fields: `requiresAction`, `actionType`, `isResolved`
5. **`detailedStatus`** has new values: `LATE_ENTRY`, `MISSED_IN`, `EARLY_PUNCH_IN_ALLOWED`, `EARLY_PUNCH_OUT_ALLOWED`

---

## Punch Flow (Step by Step)

```
Step 1: Call VALIDATE → check for conflicts
            ↓
Step 2a: No conflict (conflictType = "NONE") → go directly to RECORD PUNCH
Step 2b: Conflict found → show warning toast/modal → user confirms → call CONFIRM PUNCH
            ↓
Step 3: Done — attendance recorded
```

---

## API 1 — Validate Punch (Call Before Every IN Punch)

**Endpoint:** `POST /api/v1/attendance/punch/validate`  
**Auth:** `ATTENDANCE:APPLY` or `ATTENDANCE:ADMIN`

### Request Body

```json
{
  "empNo": "EMP001",
  "punchDate": "2025-05-06",
  "punchDirection": "IN"
}
```

| Field | Type | Required | Notes |
|-------|------|----------|-------|
| `empNo` | String | ✅ | Employee number |
| `punchDate` | String (YYYY-MM-DD) | ✅ | Date of punch |
| `punchDirection` | String | ✅ | Always `"IN"` for this call |

### Response

```json
{
  "success": true,
  "data": {
    "valid": true,
    "conflictType": "APPROVED_LEAVE",
    "requiresAction": true,
    "actionType": "WORKED_ON_LEAVE",
    "message": "You have an approved leave (Casual Leave) on this date. Your attendance will be recorded and flagged for HR review.",
    "conflictDetails": {
      "conflictName": "Casual Leave",
      "details": "2025-05-06 to 2025-05-07",
      "leaveRequestId": 42
    }
  }
}
```

### `valid` Field Behaviour — IMPORTANT CHANGE

| `valid` | Meaning | Frontend Action |
|---------|---------|----------------|
| `true` + `conflictType = "NONE"` | No conflicts | Proceed directly to **Record Punch** (API 2A) |
| `true` + `conflictType != "NONE"` | Conflict but **punch is allowed** | Show warning modal → user confirms → call **Confirm Punch** (API 2B) |
| `false` | Punch is **BLOCKED** (too early before shift) | Show error message, do NOT allow punch |

### `conflictType` Values

| Value | Situation | Warning Message to Show |
|-------|-----------|------------------------|
| `NONE` | No conflict | — (skip modal) |
| `APPROVED_LEAVE` | Employee has approved leave today | "You have an approved leave on this date. Attendance will be flagged for HR review." |
| `HOLIDAY` | Today is a public holiday | "Today is a public holiday ({holidayName}). Attendance will be flagged for HR review." |
| `WEEKOFF` | Today is employee's weekoff | "Today is your week-off. Attendance will be flagged for HR review." |

> ⚠️ **Old behaviour (REMOVED):** Previously the modal asked "Do you want to cancel your leave?". This option is gone. Leave is NEVER cancelled. Just show a warning and allow the employee to proceed.

---

## API 2A — Record Punch (No Conflict Case)

**Endpoint:** `POST /api/v1/attendance/punch`  
**Auth:** `ATTENDANCE:APPLY` or `ATTENDANCE:ADMIN`

**Use when:** `validatePunch` returns `conflictType = "NONE"`

### Request Body

```json
{
  "empNo": "EMP001",
  "branchId": 1,
  "punchDirection": "IN",
  "punchTime": "2025-05-06T09:02:00",
  "deviceId": "BIO-001",
  "punchLocation": "Main Gate"
}
```

| Field | Type | Required | Notes |
|-------|------|----------|-------|
| `empNo` | String | ✅ | |
| `branchId` | Integer | ✅ | |
| `punchDirection` | String | ✅ | `"IN"` or `"OUT"` |
| `punchTime` | DateTime (ISO) | ❌ | Defaults to server time if not sent |
| `deviceId` | String | ❌ | |
| `punchLocation` | String | ❌ | |

---

## API 2B — Confirm Punch (Conflict Case)

**Endpoint:** `POST /api/v1/attendance/punch/confirm`  
**Auth:** `ATTENDANCE:APPLY` or `ATTENDANCE:ADMIN`

**Use when:** `validatePunch` returns a conflict (`conflictType != "NONE"`) and employee confirms.

### Request Body — UPDATED FIELDS

```json
{
  "empNo": "EMP001",
  "branchId": 1,
  "punchDirection": "IN",
  "punchTime": "2025-05-06T09:02:00",
  "deviceId": "BIO-001",
  "punchLocation": "Main Gate",
  "requiresAction": true,
  "actionType": "WORKED_ON_LEAVE",
  "reason": "Emergency project"
}
```

| Field | Type | Required | Notes |
|-------|------|----------|-------|
| `empNo` | String | ✅ | |
| `branchId` | Integer | ✅ | |
| `punchDirection` | String | ✅ | |
| `punchTime` | DateTime | ❌ | Defaults to server time |
| `deviceId` | String | ❌ | |
| `punchLocation` | String | ❌ | |
| `requiresAction` | Boolean | ✅ | Copy from `validatePunch` response |
| `actionType` | String | ✅ | Copy from `validatePunch` response |
| `reason` | String | ❌ | Optional employee reason |

> ⚠️ **REMOVED FIELDS** — Do NOT send these anymore:
> - ~~`cancelLeave`~~
> - ~~`leaveRequestIdToCancel`~~
> - ~~`confirmed`~~

---

## API Response — Attendance Summary (Updated)

Both Record Punch and Confirm Punch return `AttendanceSummaryResponse`. New fields added:

```json
{
  "summaryId": 101,
  "empNo": "EMP001",
  "empName": "John Doe",
  "attendDate": "2025-05-06",
  "status": "PRESENT",
  "firstInTime": "09:02:00",
  "lastOutTime": "17:45:00",
  "totalWorkHours": 8.72,
  "isLateEntry": false,
  "isEarlyExit": false,
  "overtimeMins": 0,
  "requiresAction": true,
  "actionType": "WORKED_ON_LEAVE",
  "isResolved": false,
  "detailedStatus": {
    "mainStatus": "PRESENT",
    "detailStatus": "NORMAL",
    "lateEntry": false,
    "earlyPunchIn": false,
    "earlyPunchInWithGrace": false,
    "earlyPunchOut": false,
    "earlyPunchOutWithGrace": false,
    "missedOut": false,
    "missedIn": false,
    "minutesEarlyIn": 0,
    "minutesEarlyOut": 0,
    "minutesLate": 0,
    "statusDescription": "Normal punch in/out."
  },
  "punches": [...]
}
```

### New Fields in Response

| Field | Type | Description |
|-------|------|-------------|
| `requiresAction` | Boolean | `true` = this record needs HR attention |
| `actionType` | String | `MISSED_IN` / `MISSED_OUT` / `WORKED_ON_LEAVE` / `WORKED_ON_HOLIDAY` / `WORKED_ON_WEEKOFF` |
| `isResolved` | Boolean | `true` = HR has already resolved this |

### `detailedStatus.detailStatus` — Updated Values

| Value | Meaning |
|-------|---------|
| `NORMAL` | On-time punch in and out |
| `LATE_ENTRY` | Punched IN after grace-in time |
| `EARLY_PUNCH_IN` | Punched IN before shift start (outside earlyInMins window) |
| `EARLY_PUNCH_IN_ALLOWED` | Punched IN before shift start but within earlyInMins window |
| `EARLY_PUNCH_OUT` | Punched OUT before shift end |
| `EARLY_PUNCH_OUT_ALLOWED` | Punched OUT before shift end but within earlyOutMins window |
| `EARLY_PUNCH_IN_OUT` | Both early IN and early OUT |
| `MISSED_OUT` | Has punch IN but no punch OUT |
| `MISSED_IN` | Has punch OUT but no punch IN |

### New Fields in `detailedStatus`

| Field | Type | Description |
|-------|------|-------------|
| `lateEntry` | Boolean | `true` if punched in late |
| `missedIn` | Boolean | `true` if OUT exists but no IN |
| `minutesLate` | Integer | How many minutes late |

---

## Attendance Register Page — Action Required Section

The Attendance Register must display a **"Needs Attention"** section/tab/filter.

### What to Show

For any attendance record where `requiresAction = true` AND `isResolved = false`:

| `actionType` | Badge Color | Label | Icon |
|-------------|------------|-------|------|
| `MISSED_OUT` | 🔴 Red | Missed Punch Out | ⚠️ |
| `MISSED_IN` | 🔴 Red | Missed Punch In | ⚠️ |
| `WORKED_ON_LEAVE` | 🟠 Orange | Worked on Leave | 📋 |
| `WORKED_ON_HOLIDAY` | 🟡 Yellow | Worked on Holiday | 🏖️ |
| `WORKED_ON_WEEKOFF` | 🟡 Yellow | Worked on Weekoff | 📅 |

### Suggested UI Implementation

**Option A — Tab/Filter in Attendance Register**
```
[All Attendance] [Needs Attention (5)] [Resolved]
                               ↑ badge count of unresolved
```

**Option B — Inline badge on each row**
```
| Date       | Employee | In     | Out    | Status  | Action Needed        |
|------------|----------|--------|--------|---------|----------------------|
| 2025-05-06 | John Doe | 09:02  | —      | PRESENT | ⚠️ Missed Punch Out  |
| 2025-05-06 | Jane     | 08:30  | 17:30  | PRESENT | 📋 Worked on Leave   |
```

### Resolved State

When `isResolved = true`, show a green ✅ badge instead of the warning. Do NOT show it in the "Needs Attention" filter.

> 📌 **Note:** The "Resolve" button / HR action API endpoint is planned but not yet implemented in this release. Show the badge as read-only for now. A separate API will be added for HR to mark records as resolved.

---

## Error Handling — Blocked Punch

If punch is blocked (too early before shift), the backend returns HTTP `500` with:

```json
{
  "success": false,
  "message": "Punch-in too early. Shift starts at 09:00. Earliest allowed punch-in is 07:00."
}
```

Frontend should show this as a blocking error (not a warning), and the punch button should be disabled with the message shown.

---

## Summary of Frontend Changes Needed

| Area | Change |
|------|--------|
| Punch validate call | Keep as-is, but update response handling |
| Conflict warning modal | Remove "Cancel Leave" option entirely. Only show "Proceed" / "Cancel" |
| Confirm punch body | Replace `cancelLeave`/`leaveRequestIdToCancel` with `requiresAction`/`actionType` |
| Attendance Register table | Add `requiresAction`, `actionType`, `isResolved` column/badge |
| Attendance Register filter | Add "Needs Attention" tab/filter using `requiresAction = true && isResolved = false` |
| `detailedStatus` display | Handle new values: `LATE_ENTRY`, `MISSED_IN`, `EARLY_PUNCH_IN_ALLOWED`, `EARLY_PUNCH_OUT_ALLOWED` |
| Error handling | Handle blocked punch (HTTP error) separately from conflict warnings |
