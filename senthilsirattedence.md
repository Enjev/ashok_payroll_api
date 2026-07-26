# Attendance Logic & Validations - Complete Guide

## Overview
The payroll system implements a comprehensive attendance tracking system with punch-in/out recording, conflict detection, and action-required flagging. This document consolidates all business logic, validations, and data flows.

---

## 1. Core Components

### 1.1 Key Entities
- **EmpAttendRawPunch**: Individual punch records (each IN/OUT action)
- **EmpAttendDailySummary**: Daily attendance summary (one per employee per day)
- **EmpShiftRoster**: Employee shift assignment for a date range
- **MasterShift**: Shift master data with timing rules and thresholds
- **EmpLeaveRequest**: Leave requests (APPROVED/PENDING/REJECTED)
- **EmpPermission**: Permission/On-Duty requests

### 1.2 Key Services
- **AttendanceService**: Main service handling all punch, validation, and summary logic
- **AttendanceController**: REST endpoints for punch recording and queries

---

## 2. Pre-Requisites

### 2.1 Shift Assignment
Every employee should have an active **EmpShiftRoster** for the punch date containing:
- **Start/End Time**: `shift.startTime`, `shift.endTime`
- **Grace Periods**: `graceInTime`, `graceOutTime`
- **Early Window**: `earlyInMins`, `earlyOutMins`
- **Duration**: `workDurationMins`, `breakDurationMins`

**If no shift assigned**: Punch is allowed freely without shift-based validations.

### 2.2 Attendance Date
`attendDate` on `EmpAttendDailySummary` = **Shift Start Date** (not the physical clock date for night shifts)

---

## 3. Punch Validation Flow

### 3.1 Validation Pipeline

```
┌─────────────────────────────────────────────────────────────────┐
│  PRE-PUNCH VALIDATION                                           │
│  ├─ validatePunchConflicts() - Check leave/holiday/weekoff      │
│  ├─ validateEarlyPunch() - Check if punch too early             │
│  └─ Early block before allowed window                           │
└─────────────────────────────────────────────────────────────────┘
                           ↓
         Conflict Found?        No Conflict?
         ↓                      ↓
    Return Valid=true    recordPunch()
    with conflictType           ↓
         ↓              Create/Update EmpAttendDailySummary
    Frontend shows             ↓
    warning → confirm      updateDailySummary()
         ↓                      ↓
    confirmPunch()         updateDetailedStatus()
         ↓
    recordPunch() + flag
    requiresAction=true
```

### 3.2 Conflict Checks (validatePunchConflicts)

**Applies to**: IN punches only  
**OUT punches**: Always allowed

| Priority | Check | Response | Behaviour |
|----------|-------|----------|-----------|
| 1 | Approved leave covering punch date | `conflictType="APPROVED_LEAVE"`, `valid=true` | ✅ Punch allowed → flag `requiresAction=WORKED_ON_LEAVE` |
| 2 | Punch date is public holiday (by branch) | `conflictType="HOLIDAY"`, `valid=true` | ✅ Punch allowed → flag `requiresAction=WORKED_ON_HOLIDAY` |
| 3 | Punch date is employee's weekoff (Sunday) | `conflictType="WEEKOFF"`, `valid=true` | ✅ Punch allowed → flag `requiresAction=WORKED_ON_WEEKOFF` |
| — | No conflicts | `conflictType="NONE"`, `valid=true` | ✅ Proceed directly — no action required |

**Key Change**: Leave is **NOT** cancelled automatically. Employee worked — HR resolves separately.

---

## 4. Early Punch Validation

### 4.1 Logic
**Validation Method**: `validateEarlyPunch(empNo, punchDate, punchTime, direction)`

```
If direction != "IN":
    Return false (no early punch check)

If no shift roster for date:
    Return false (no validation applied)

punchLocalTime = punchTime.toLocalTime()
shiftStart = shift.startTime

If punchLocalTime >= shiftStart:
    Return false (on-time, not early)

Calculate allowed earliest time:
    earlyWindowMins = shift.earlyInMins ?? 120 (default 120 minutes)
    allowedEarliestTime = shiftStart - earlyWindowMins

If punchLocalTime < allowedEarliestTime:
    ❌ BLOCK PUNCH (throw IllegalStateException)
    Message: "Punch-in too early. Shift starts at HH:mm. 
              Earliest allowed punch-in is HH:mm."

If punchLocalTime >= allowedEarliestTime:
    ✅ ALLOW PUNCH
    Return true (flagged as EARLY_PUNCH_IN)
```

### 4.2 Example
```
Shift Start: 09:00
earlyInMins: 30
Allowed Earliest: 08:30

Punch at 08:15 → ❌ BLOCKED (too early)
Punch at 08:30 → ✅ ALLOWED (early, flagged)
Punch at 08:45 → ✅ ALLOWED (early, flagged)
Punch at 09:00 → ✅ ALLOWED (on-time)
Punch at 10:00 → ✅ ALLOWED (late)
```

---

## 5. Punch Recording

### 5.1 Process (recordPunch)
1. Validate employee and branch exist
2. Use provided `punchTime` or default to `LocalDateTime.now()`
3. Check early punch using `validateEarlyPunch()`
4. Get or create `EmpAttendDailySummary`
5. Create `EmpAttendRawPunch` record
6. Call `updateDailySummary()` to recalculate metrics
7. Save and return response

### 5.2 Key Punch Fields
- `empNo`: Employee ID
- `branchId`: Branch
- `punchDirection`: "IN" or "OUT"
- `punchTime`: ISO DateTime (optional, defaults to now)
- `deviceId`: Bio-metric device ID (optional)
- `punchLocation`: Location of punch (optional)
- `isEarlyPunch`: Boolean flag (set during validation)

---

## 6. Punch Pair Selection (CRITICAL)

For any given attendance day, employee may punch IN/OUT multiple times.

### 6.1 Selection Rules
```
Last IN     = Latest (maximum) punch time with direction="IN"
First OUT   = Earliest (minimum) punch time with direction="OUT"

Effective work window = Last IN → First OUT
```

### 6.2 Examples
```
Multiple INs: 08:00, 09:00, 10:00, 11:00 → Use 11:00
Multiple OUTs: 15:00, 16:00, 17:00 → Use 15:00

Effective work window: 11:00 → 15:00 = 4 hours
```

### 6.3 Implementation
```java
// Sorting all punches by time
List<EmpAttendRawPunch> punches = summary.getPunches();
punches.sort((p1, p2) -> p1.getPunchTime().compareTo(p2.getPunchTime()));

LocalTime lastIn = null;
LocalTime firstOut = null;

for (EmpAttendRawPunch punch : punches) {
    if ("IN".equals(punch.getPunchDirection())) {
        lastIn = punch.getPunchTime().toLocalTime(); // keep overwriting → last
    } else if ("OUT".equals(punch.getPunchDirection())) {
        if (firstOut == null) firstOut = punch.getPunchTime().toLocalTime();
    }
}

summary.setFirstInTime(lastIn);   // semantically = last IN
summary.setLastOutTime(firstOut); // semantically = first OUT
```

---

## 7. Punch-IN Flags

### 7.1 Late Entry Logic
```
Using: lastPunchIn (latest IN), shift.startTime, shift.graceInTime

If graceInTime is set:
    lateThreshold = shift.graceInTime
Else:
    lateThreshold = shift.startTime

If lastPunchIn > lateThreshold:
    isLateEntry = true
    minutesLate = time_difference(lastPunchIn, lateThreshold)
Else:
    isLateEntry = false
    minutesLate = 0
```

### 7.2 Early Punch IN Flags
```
Using: lastPunchIn, shift.startTime, shift.earlyInMins

If lastPunchIn >= shift.startTime:
    earlyPunchIn = false → normal flow

If lastPunchIn < shift.startTime:
    earlyWindowMins = shift.earlyInMins ?? 120
    allowedEarliest = shift.startTime - earlyWindowMins
    minutesEarlyIn = time_difference(lastPunchIn, shift.startTime)
    
    If shift.earlyInMins is set AND lastPunchIn >= allowedEarliest:
        earlyPunchInWithGrace = true
        detailStatus = "EARLY_PUNCH_IN_ALLOWED"
    Else:
        earlyPunchIn = true
        detailStatus = "EARLY_PUNCH_IN"
```

---

## 8. Punch-OUT Flags

### 8.1 Early Exit Logic
```
Using: firstPunchOut (earliest OUT), shift.endTime, shift.earlyOutMins

If earlyOutMins is set:
    earlyThreshold = shift.endTime - earlyOutMins
Else:
    earlyThreshold = shift.graceOutTime ?? shift.endTime

If firstPunchOut < earlyThreshold:
    If earlyOutMins > 0 AND firstPunchOut >= (shift.endTime - earlyOutMins):
        earlyPunchOutWithGrace = true
        detailStatus = "EARLY_PUNCH_OUT_ALLOWED"
    Else:
        earlyPunchOut = true
        detailStatus = "EARLY_PUNCH_OUT"
    minutesEarlyOut = time_difference(firstPunchOut, shift.endTime)
Else:
    earlyPunchOut = false
    minutesEarlyOut = 0
```

### 8.2 Overtime Logic
```
If firstPunchOut > shift.endTime:
    overtimeMins = time_difference(shift.endTime, firstPunchOut)
Else:
    overtimeMins = 0
```

---

## 9. Action-Required Conditions

Attendance records flagged with `requiresAction=true` need HR/admin attention.

| Action Type | Trigger | Resolution |
|-------------|---------|-----------|
| `MISSED_OUT` | Has IN punch but NO OUT punch for day | HR manually enters actual punch-out time |
| `MISSED_IN` | Has OUT punch but NO IN punch for day | HR manually enters actual punch-in time |
| `WORKED_ON_LEAVE` | Punched IN on day with approved leave | HR decides: keep as worked / retain leave |
| `WORKED_ON_HOLIDAY` | Punched IN on public holiday | HR marks: OT / holiday pay / comp-off |
| `WORKED_ON_WEEKOFF` | Punched IN on employee's weekoff | HR marks: OT / comp-off |

### 9.1 Fields on EmpAttendDailySummary
```sql
requires_action       BOOLEAN DEFAULT false
action_type           VARCHAR(50) NULL
is_resolved           BOOLEAN DEFAULT false
resolved_by           VARCHAR(50) NULL (employee number of resolver)
resolved_at           TIMESTAMP NULL
```

### 9.2 Detection Logic (updateDailySummary)
```java
boolean hasPunchIn  = punches.stream().anyMatch(p -> "IN".equals(p.getPunchDirection()));
boolean hasPunchOut = punches.stream().anyMatch(p -> "OUT".equals(p.getPunchDirection()));

if (hasPunchIn && !hasPunchOut) {
    summary.setRequiresAction(true);
    summary.setActionType("MISSED_OUT");
} else if (!hasPunchIn && hasPunchOut) {
    summary.setRequiresAction(true);
    summary.setActionType("MISSED_IN");
}
```

---

## 10. Total Work Minutes Calculation

### 10.1 Formula
```
effectiveWorkMins = duration(lastPunchIn → firstPunchOut)
                  + approvedPermissionMins
                  + approvedOnDutyMins

totalWorkHours = effectiveWorkMins / 60.0 (with decimal rounding)
```

### 10.2 Permissions Included
- **Permission**: Leave-in-lieu or short-duration work-from-home
- **On-Duty**: Official business outside office

Both are fetched from `EmpPermission` table where:
- Status = "APPROVED"
- reqDate = attendDate
- reqType = "PERMISSION" or "ON_DUTY"

---

## 11. Attendance Status Determination

### 11.1 Priority Order (top = highest)
```
1. No IN punch at all                          → ABSENT
2. Has IN but NO OUT punch                     → (flagged MISSED_OUT + status logic below)
3. effectiveWorkMins < expectedWorkMins / 2   → HALF_DAY
4. onDutyMins > 0                             → ON_DUTY
5. Otherwise (has IN + OUT, enough hours)     → PRESENT
```

### 11.2 Half-Day Logic
```
Definition: Worked strictly LESS than half of total shift duration

expectedWorkMins = shift.workDurationMins 
                   ?? (duration(shift.endTime - shift.startTime) 
                       - (shift.breakDurationMins ?? 0))

If effectiveWorkMins < expectedWorkMins / 2.0:  // strict <, not <=
    status = "HALF_DAY"
Else:
    status = "PRESENT"
```

### 11.3 Examples
```
Shift: 09:00-17:00 (8 hours = 480 minutes)
Break: 60 minutes
Expected: 480 - 60 = 420 minutes
Half: 210 minutes (7.5 minutes more = PRESENT)

Worked 210 minutes → HALF_DAY
Worked 209 minutes → HALF_DAY
Worked 211 minutes → PRESENT
```

---

## 12. Detailed Status Values

Returned in `DetailedAttendanceStatusDTO.detailStatus` for granular attendance classification:

| Status | When |
|--------|------|
| `NORMAL` | No early/late anomalies |
| `LATE_ENTRY` | Last IN > graceInTime (or startTime if grace null) |
| `EARLY_PUNCH_IN` | Last IN before shift start, outside earlyInMins window |
| `EARLY_PUNCH_IN_ALLOWED` | Last IN before start but within earlyInMins window |
| `EARLY_PUNCH_OUT` | First OUT before shift end, outside earlyOutMins window |
| `EARLY_PUNCH_OUT_ALLOWED` | First OUT before end but within earlyOutMins window |
| `EARLY_PUNCH_IN_OUT` | Both early IN and early OUT (outside windows) |
| `MISSED_IN` | Has OUT but no IN |
| `MISSED_OUT` | Has IN but no OUT |

---

## 13. API Endpoints

### 13.1 Validate Punch (Pre-Validation)
```
POST /api/v1/attendance/punch/validate
Auth: ATTENDANCE:APPLY or ATTENDANCE:ADMIN

Request:
{
  "empNo": "EMP001",
  "punchDate": "2025-05-06",
  "punchDirection": "IN"
}

Response (Conflict Case):
{
  "success": true,
  "data": {
    "valid": true,
    "conflictType": "APPROVED_LEAVE",
    "requiresAction": true,
    "actionType": "WORKED_ON_LEAVE",
    "message": "You have an approved leave...",
    "conflictDetails": {
      "conflictName": "Casual Leave",
      "details": "2025-05-06 to 2025-05-07",
      "leaveRequestId": 42
    }
  }
}

Response (No Conflict):
{
  "success": true,
  "data": {
    "valid": true,
    "conflictType": "NONE",
    "message": "Punch-in is allowed"
  }
}
```

### 13.2 Record Punch (No Conflict)
```
POST /api/v1/attendance/punch
Auth: ATTENDANCE:APPLY or ATTENDANCE:ADMIN

Use when: validatePunch returns conflictType="NONE"

Request:
{
  "empNo": "EMP001",
  "branchId": 1,
  "punchDirection": "IN",
  "punchTime": "2025-05-06T09:02:00",
  "deviceId": "BIO-001",
  "punchLocation": "Main Gate"
}

Response: AttendanceSummaryResponse (see section 13.4)
```

### 13.3 Confirm Punch (Conflict Case)
```
POST /api/v1/attendance/punch/confirm
Auth: ATTENDANCE:APPLY or ATTENDANCE:ADMIN

Use when: validatePunch returns conflictType != "NONE" and employee confirms

Request:
{
  "empNo": "EMP001",
  "branchId": 1,
  "punchDirection": "IN",
  "punchTime": "2025-05-06T09:02:00",
  "deviceId": "BIO-001",
  "punchLocation": "Main Gate",
  "requiresAction": true,
  "actionType": "WORKED_ON_LEAVE",
  "reason": "Optional reason"
}

Fields:
- requiresAction: Copy from validatePunch response
- actionType: Copy from validatePunch response
- reason: Optional employee comment

Response: AttendanceSummaryResponse
```

### 13.4 Attendance Summary Response
```json
{
  "summaryId": 101,
  "empNo": "EMP001",
  "empName": "John Doe",
  "branchId": 1,
  "branchName": "Main Office",
  "attendDate": "2025-05-06",
  "shiftId": 5,
  "shiftName": "General Shift",
  "shiftStartTime": "09:00:00",
  "shiftEndTime": "17:00:00",
  "firstInTime": "09:02:00",
  "lastOutTime": "17:45:00",
  "totalWorkHours": 8.72,
  "status": "PRESENT",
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
  "isLateEntry": false,
  "isEarlyExit": false,
  "overtimeMins": 45,
  "permissionMins": 0,
  "onDutyMins": 0,
  "onDutyLocation": null,
  "requiresAction": false,
  "actionType": null,
  "isResolved": false,
  "punches": [
    {
      "punchId": 1001,
      "punchTime": "2025-05-06T09:02:00",
      "punchDirection": "IN",
      "deviceId": "BIO-001",
      "punchLocation": "Main Gate"
    },
    {
      "punchId": 1002,
      "punchTime": "2025-05-06T17:45:00",
      "punchDirection": "OUT",
      "deviceId": "BIO-001",
      "punchLocation": "Main Gate"
    }
  ],
  "updatedDateTime": "2025-05-06T17:45:30"
}
```

---

## 14. Data Flow Diagram

```
Employee Punches IN/OUT
      ↓
validatePunchConflicts()
      ├─ Check: Approved Leave? → CONFLICT
      ├─ Check: Public Holiday? → CONFLICT
      ├─ Check: Weekoff (Sunday)? → CONFLICT
      └─ No conflicts → PROCEED
      ↓
validateEarlyPunch() [IN only]
      ├─ punchTime < allowedEarliestTime? → ❌ BLOCK
      ├─ punchTime >= allowedEarliestTime? → Flag + ✅ ALLOW
      └─ No shift assigned? → ✅ ALLOW
      ↓
recordPunch() / confirmPunch()
      ├─ Create EmpAttendRawPunch record
      ├─ Add to EmpAttendDailySummary.punches
      └─ Call updateDailySummary()
      ↓
updateDailySummary()
      ├─ Extract: lastPunchIn, firstPunchOut
      ├─ Calc: effectiveWorkMins
      ├─ Calc: Status (PRESENT/HALF_DAY/ABSENT/ON_DUTY)
      ├─ Detect: MISSED_IN / MISSED_OUT
      ├─ Check: Leave/Holiday/Weekoff → Set requiresAction
      └─ Set: isLateEntry, isEarlyExit, overtimeMins
      ↓
calculateDetailedStatus()
      ├─ Determine: detailStatus (LATE_ENTRY, EARLY_PUNCH_IN, etc.)
      ├─ Calc: minutesLate, minutesEarlyIn, minutesEarlyOut
      └─ Build: DetailedAttendanceStatusDTO
      ↓
Return: AttendanceSummaryResponse
```

---

## 15. Known Issues & Fixes

| Issue | Location | Impact | Fix |
|-------|----------|--------|-----|
| Punch pair selection uses FIRST IN instead of LAST IN | `updateDailySummary()` | Work duration incorrectly calculated | Change selection logic (done in current code) |
| Grace period hardcoded to 5 minutes | `calculateDetailedStatus()` | Ignores shift-configured grace periods | Use `shift.graceInTime` / `shift.graceOutTime` (done) |
| Weekoff hardcoded to Sunday | `validatePunchConflicts()` | Cannot configure different weekoffs per branch | Use weekoff field from shift/roster config |
| Half-day condition uses `<=` | Old code | Exactly half day counted as half-day (incorrect) | Change to strict `<` comparison (done) |
| Leave cancel option in frontend | Old punch flow | Leaves never cancelled; HR decides | Removed from API (done) |

---

## 16. Testing Scenarios

### Scenario 1: Normal Day
```
Shift: 09:00-17:00
Punch IN: 09:05 → isLateEntry=true (5 mins late)
Punch OUT: 17:00 → Normal exit
Result: status="PRESENT", detailStatus="LATE_ENTRY"
```

### Scenario 2: Early Punch IN (within window)
```
Shift: 09:00-17:00, earlyInMins=30
Punch IN: 08:45 → Within window, allowed
Result: isEarlyPunch=true, detailStatus="EARLY_PUNCH_IN_ALLOWED"
```

### Scenario 3: Early Punch IN (blocked)
```
Shift: 09:00-17:00, earlyInMins=30
Punch IN: 08:20 → Before allowedEarliest (08:30)
Result: ❌ BLOCKED - IllegalStateException thrown
```

### Scenario 4: Punch on Approved Leave
```
Employee has APPROVED leave on 2025-05-06
Punch IN: 09:05
validatePunch() returns: valid=true, conflictType="APPROVED_LEAVE"
Frontend shows warning → User confirms
confirmPunch() records punch + sets requiresAction="WORKED_ON_LEAVE"
HR reviews and resolves (e.g., convert to worked day)
```

### Scenario 5: Missed Punch OUT
```
Punch IN: 09:05
No Punch OUT for the day
updateDailySummary() detects: hasPunchIn=true, hasPunchOut=false
Result: status="PRESENT", requiresAction=true, actionType="MISSED_OUT"
HR manually enters actual punch-out time → Set isResolved=true
```

### Scenario 6: Half-Day Work
```
Shift: 09:00-17:00 (480 mins), break=60 mins
Expected: 420 minutes
Punch IN: 09:05, Punch OUT: 12:00 → 175 minutes
Half-threshold: 210 minutes
175 < 210 → Result: status="HALF_DAY"
```

---

## 17. Configuration Reference

### MasterShift Fields Used
```
startTime          LocalTime   Required   Shift start time
endTime            LocalTime   Required   Shift end time
graceInTime        LocalTime   Optional   Late entry threshold
graceOutTime       LocalTime   Optional   Early exit threshold
earlyInMins        Integer     Optional   Minutes before shift start allowed for early punch
earlyOutMins       Integer     Optional   Minutes before shift end allowed for early punch
workDurationMins   Integer     Optional   Expected total work minutes (used for half-day)
breakDurationMins  Integer     Optional   Break duration in minutes (deducted from expected work)
```

### Default Values
```
earlyInMins:        120 minutes (if null)
graceInTime:        startTime (if null)
graceOutTime:       endTime (if null)
breakDurationMins:  0 minutes (if null)
```

---

## 18. Summary Checklist

### For Backend Developers
- ✅ Early punch validation blocks before allowed window
- ✅ Punch pairs use LAST IN and FIRST OUT
- ✅ Half-day condition is strict `<` not `<=`
- ✅ Leave is NOT cancelled on punch-in
- ✅ Action-required flags prevent loss of data
- ✅ Detailed status includes all anomalies

### For Frontend Integration
- ✅ Validate punch before recording (pre-check for conflicts)
- ✅ Show warning modal if conflict found
- ✅ Confirm punch after user approval
- ✅ Pass `requiresAction` + `actionType` through to confirm endpoint
- ✅ Display attendance register with "Needs Attention" indicators
- ✅ Allow HR to resolve flagged records

### For HR Users
- ✅ Review "Needs Attention" attendance records daily
- ✅ Take action: approve as worked / retain leave / mark OT
- ✅ Mark record as resolved (`isResolved=true`)
- ✅ Document reason in resolution comments

