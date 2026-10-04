# Allowance & Deduction: Detailed Logics and Calculations

This document details the complete end-to-end logic, database rules, and exact mathematical calculations for **Food Deduction (Mess Fee)**, **Travel / Bus Deduction**, and **Attendance Incentive / Reward**.

---

## 1. Architecture Overview: Two-Tier Processing

The system processes these variables at two distinct levels:
1. **Monthly Assignment Module (`AssignAllowanceAndDeduction.tsx` / `AllowanceDeductionService.java`)**:
   - Used by HR/Admin to preview and pre-assign variable monthly allowances and deductions.
   - Calculates estimated amounts automatically based on monthly attendance summaries and master rule tables before saving.
2. **Core Payroll Calculation Engine (`SalaryCalculationService.java` & `SalaryFormula.java`)**:
   - Executed during final monthly payroll generation.
   - If an ad-hoc assignment exists from the Assignment Module, the engine respects the assigned amount.
   - If **no ad-hoc record exists**, the engine dynamically evaluates the master tables against finalized attendance data, computes deductions/rewards, protects net pay from turning negative, and carries forward unrecovered balances.

---

## 2. Food Deduction / Mess Fee Logic & Calculation

### Master Data Source
- **Entity**: `MasterFoodDeduction` (`master_food_deduction`)
- **Key Fields**:
  - `deductionAmountPerDay`: Daily food deduction rate (₹/day).
  - `deductOnPresent`: `1` = deduct for days worked/present; `0` = do not deduct.
  - `deductOnAbsent`: `1` = deduct for absent days; `0` = do not deduct.
  - `accommodationProvided`: `1` = hosteller/resident; `0` = day scholar/non-resident.
  - `salaryCategory`: Associated salary category (Staff, Worker, etc.).
  - `status`: `1` = Active, `0` = Inactive.

### Calculation Formulas

#### A. In the Assignment UI (`AssignAllowanceAndDeduction.tsx`)
```typescript
// 1. Determine daily rate from matching master rule
dailyRate = rule.deductionAmountPerDay;

// 2. Determine deductible days from employee monthly attendance
presentDays = attend.presentDays + attend.holidayWorkedDays;
deductDays = 0;

if (rule.deductOnPresent === 1) {
    deductDays += presentDays;
}
if (rule.deductOnAbsent === 1) {
    deductDays += attend.absentDays;
}

// 3. Final Amount
foodDeductionAmount = Math.round(dailyRate * deductDays * 100) / 100;
```

#### B. In the Payroll Engine (`SalaryCalculationService.java`)
```java
// If no manual ad-hoc food assignment exists:
BigDecimal deductDays = BigDecimal.ZERO;

if (fd.getDeductOnPresent() != null && fd.getDeductOnPresent() == 1) {
    // Uses worked days (holiday worked is accounted separately)
    deductDays = deductDays.add(days.worked());
}
if (fd.getDeductOnAbsent() != null && fd.getDeductOnAbsent() == 1) {
    deductDays = deductDays.add(days.absent());
}

// Cap deductible days to calendar days in period
deductDays = deductDays.min(BigDecimal.valueOf(calendarDaysInPeriod));

// Multiply by master rate
foodDeduction = fd.getDeductionAmountPerDay().multiply(deductDays);
```

---

## 3. Travel / Bus Deduction Logic & Calculation

### Master Data Source
- **Entities**:
  - `MasterTravelDeduction` (`master_travel_deduction`): Defines routes and `deductionAmountPerDay`.
  - `EmpTravelDeductionAssignment` (`emp_travel_deduction_assignment`): Maps individual employees (`empNo`) to a specific travel route rule.
- **Key Fields**:
  - `deductionAmountPerDay`: Daily rate for travel (₹/day).
  - `salaryCategory` (optional fallback): General category rate if not assigned specifically.

### Calculation Formulas

#### A. In the Assignment UI (`AssignAllowanceAndDeduction.tsx`)
```typescript
// 1. Resolve rate: Employee assignment priority, category rate fallback
if (ruleEmpRateMap.has(empNo)) {
    dailyRate = ruleEmpRateMap.get(empNo);
} else if (catRuleRateMap.has(empCatId)) {
    dailyRate = catRuleRateMap.get(empCatId);
}

// 2. Deductible days = Present days + Worked Holidays
presentDays = attend.presentDays + attend.holidayWorkedDays;

// 3. Final Amount
travelDeductionAmount = Math.round(dailyRate * presentDays * 100) / 100;
```

#### B. In the Payroll Engine (`SalaryCalculationService.java`)
```java
// If no manual ad-hoc travel assignment exists:
for (EmpTravelDeductionAssignment ta : travelAssignmentsForEmp) {
    if (ta.getTravelDeduction() != null && ta.getTravelDeduction().getDeductionAmountPerDay() != null) {
        BigDecimal dailyRate = ta.getTravelDeduction().getDeductionAmountPerDay();
        BigDecimal deductDays = days.worked().add(days.holidayWorked());
        travelDeduction = travelDeduction.add(dailyRate.multiply(deductDays));
    }
}
```

---

## 4. Attendance Incentive / Reward Logic & Calculation

### Master Data Source
- **Entity**: `MasterAttendanceReward` (`master_attendance_reward` / `bonus_master`)
- **Key Fields**:
  - `salaryCategory`: Salary category (Staff, Worker, etc.).
  - `minLeaves`: Lower threshold of leaves (inclusive).
  - `maxLeaves`: Upper threshold of leaves (inclusive).
  - `rewardAmount`: Fixed reward amount (₹).
  - `status`: `1` = Active.

### Calculation Formulas

#### A. In the Assignment UI (`AssignAllowanceAndDeduction.tsx`)
```typescript
// 1. Total leaves = Approved Leave Days + Absent Days
empLeaves = (attend.leaveDays || 0) + (attend.absentDays || 0);

// 2. Match rule within leave range [minLeaves, maxLeaves]
rule = rewardRules.find(r =>
    r.salaryCategoryId === empCatId &&
    empLeaves >= Number(r.minLeaves) &&
    empLeaves <= Number(r.maxLeaves)
);

// 3. Final Reward Amount
attendanceRewardAmount = rule ? Number(rule.rewardAmount || 0) : 0;
```

#### B. In the Payroll Engine (`SalaryCalculationService.java`)
```java
BigDecimal totalLeaves = days.paidLeave().add(days.absent());

for (MasterAttendanceReward r : ctx.attendanceRewardsByCategoryId.getOrDefault(catId, List.of())) {
    if (totalLeaves.compareTo(r.getMinLeaves()) >= 0 && totalLeaves.compareTo(r.getMaxLeaves()) <= 0) {
        attendanceReward = attendanceReward.add(r.getRewardAmount());
    }
}
```

> **Note**: Attendance reward is an **earning component**. It is added directly to the employee's total earnings and is **not** subject to proration (earned in full if conditions are met).

---

## 5. Integration in Final Salary Calculation (`SalaryFormula.java`)

When `SalaryFormula.compute()` compiles all components together:

### Step 1: Compute Total Earnings
$$\text{Total Earnings} = \text{Gross Earned (Prorated Components)} + \text{Incentives} + \text{Attendance Reward}$$

### Step 2: Statutory & Obligation Deductions
$$\text{Statutory Deductions} = \text{PF (Employee)} + \text{ESI (Employee)}$$
$$\text{Other Deductions} = \text{Loan EMIs} + \text{Salary Advances} + \text{Court Attachments} + \text{PT} + \text{TDS}$$

### Step 3: Priority Deductions & Net Pay Protection
To ensure deductions do not produce negative net pay, employer recoveries (Travel & Food) are prioritized and capped:

```java
// Remaining balance available for employer recoveries:
BigDecimal remaining = totalEarnings.subtract(statutory).subtract(otherDeductionTotal).max(BigDecimal.ZERO);

// 1. Apply Travel Deduction (Priority 1 Recovery)
BigDecimal appliedTravel = requestedTravel.min(remaining);
remaining = remaining.subtract(appliedTravel);

// 2. Apply Food Deduction (Priority 2 Recovery)
BigDecimal appliedFood = requestedFood.min(remaining);

// 3. Track Carried Forward (Unrecovered balances due to net pay cap)
BigDecimal carriedForward = requestedTravel.subtract(appliedTravel)
                             .add(requestedFood.subtract(appliedFood));

// 4. Compute Total Deductions
BigDecimal totalDeductions = statutory.add(otherDeductionTotal).add(appliedTravel).add(appliedFood);

// 5. Final Net Pay
BigDecimal netPay = RoundingPolicy.net(totalEarnings.subtract(totalDeductions));
```

---

## 6. Summary Comparison Matrix

| Component | Type | Rate Source | Day Formula | Capped at Remaining Earnings? |
| :--- | :--- | :--- | :--- | :--- |
| **Food / Mess** | Deduction | `master_food_deduction` | `(worked × deductOnPresent) + (absent × deductOnAbsent)` | **Yes** (Unrecovered balance carries forward) |
| **Travel / Bus** | Deduction | `master_travel_deduction` & `emp_travel_deduction_assignment` | `worked + holidayWorked` | **Yes** (Unrecovered balance carries forward) |
| **Attendance Incentive** | Earning | `master_attendance_reward` | Flat reward if `(leaves + absent)` falls in `[minLeaves, maxLeaves]` | **N/A** (Adds to gross earnings) |
