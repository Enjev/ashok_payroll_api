# Fix Verification — Follow-ups for the Team

**Date:** 2026-10-03
**Checked:** `ashok-payroll-api` `development` @ `cab4e5f` and `ashok-payroll-client` `Development` @ `6423af7`, against `docs/FRONTEND_BACKEND_INCONSISTENCY_AUDIT.md`.
**Method:** Code and diff review only. Nothing was run against a live API or in a browser. Items marked **[confirmed]** were re-checked by hand. The rest come from the review and should be confirmed when you start on them.
**Paths:** `API` = `ashok-payroll-api/src/main/java/com/jeevantech/payroll`, `WEB` = `ashok-payroll-client/src`.

This file has three parts:
1. **New defects** introduced by the fix commits (N1–N20).
2. **Regressions** — the fix made the original problem worse (R1–R4).
3. **Partial fixes** — part of the problem is fixed, the rest still needs doing (P1–P34).

Items not touched at all are still listed in the original audit file under their IDs (A1, A6, A7, A12, A28, A30, … U14, U17, U18, U31, U33–U36, U39).

## Working rules for every item below

1. **Build before you push.** Run `./mvnw -q -DskipTests compile test-compile` (API) and `npx tsc --noEmit` (client). Do it on the *merged* branch, not only on your branch.
2. **Unit tests are deferred for now.** Don't spend time writing them in this round. Instead, check each item by hand against its "Acceptance check" (run the screen or call the endpoint) before you say it is done. Where an acceptance check says "test", read it as a manual check. Tests will be planned separately later.
3. **Change both sides of a contract in the same PR** (client and API), or open a follow-up and link it.
4. **Keep fix commits small and honest.** One issue per commit, and a message that says what changed. Don't mix permission rewrites or refactors into a fix.
5. **Don't loosen a rule to hide a mismatch.** Decide which side is right, then change the other.

---

# Part 1 — New defects introduced by the fixes

## Blockers (nothing can ship until these are fixed)

### N1. The API does not compile [confirmed]
- **Where:** `API/service/attendance/OvertimeService.java:143` and `:373` call `resolveDefaultOtMultiplier(String)`. The method at `:512` takes an `EmpMaster`.
- **Cause:** Commit `da1568d` changed the method signature. Commit `1f70e84` added two callers with the old signature. Merge `58ee743` combined them and nobody compiled it.
- **Fix:** Pass the `EmpMaster` (load it, or use the one already in scope; see the call at `:402` that already passes `decide.getEmployee()`). Also remove the duplicated assignment at `:143`, which overwrites the multiplier computed just above it.
- **Acceptance check:** `./mvnw -q -DskipTests compile test-compile` passes, and a unit test covers an OT request that gets the category's multiplier.

### N2. `payment_date` column has no migration [confirmed]
- **Where:** `API/entity/salary/EmpLoanRepayment.java:44` maps `payment_date`. No file in `src/main/resources/db/migration` creates it. `application.yml:58` uses `ddl-auto: validate`.
- **Effect:** The app fails at startup, or loan queries fail.
- **Fix:** Add `V2_125__add_loan_repayment_payment_date.sql` with `ALTER TABLE emp_loan_repayment ADD COLUMN IF NOT EXISTS payment_date DATE;` (check the real table name in the entity). Backfill existing rows if needed.
- **Acceptance check:** Start the app on a clean DB and on a copy of staging (baselined at 2.067). Record a manual repayment and read it back.

### N3. Record Manual Payment screen always fails
- **Where:** `WEB/pages/Salary/Loans/RecordManualPayment.tsx:55` calls `Salary.getLoan` → `GET salary/loans/{id}` (`WEB/services/api.services.tsx:~3933`). `SalaryLoanController` has no `GET /{id}`.
- **Effect:** The screen always shows "Failed to load loan details". Before the change it found the loan in the first 50 results.
- **Fix:** Either add `GET /salary/loans/{id}` to the controller (preferred, with a permission check), or fetch the loan by id through an existing endpoint. Delete the second dead `getLoan` at `api.services.tsx:~6236` that calls `salary/loans/` with a trailing slash.
- **Acceptance check:** Open a loan beyond the 50th in the list, record a payment, and see the schedule update.

### N4. Two client tests fail
- **Where:** `WEB/constants/pageAccess.ts:81` has `"reports/work-grade-report": [["REPORT_WORK_VALIDATION:VIEW_ALL","PAYROLL_SETTINGS:VIEW_ALL","SUPER_ADMIN"]]`. `pageAccess.test.ts` requires every entry to be `ENTITY:OP` and forbids retired permissions.
- **Fix:** Remove the bare `"SUPER_ADMIN"` (super admins are handled elsewhere — check how other rows do it). Decide whether `PAYROLL_SETTINGS:VIEW_ALL` belongs on that row; it looks accidental.
- **Acceptance check:** `CI=true npm test -- --watchAll=false` passes.

## High

### N5. Global page-size cap raised from 100 to 10,000
- **Where:** `API/config/PaginationConfig.java:16` (commit `02468d5`). Done to work around the overtime report (U11) and the allowance report (A28).
- **Effect:** Any endpoint can now be asked for 10,000 rows. Memory and denial-of-service risk. It also did not fix A28.
- **Fix:** Put the cap back to 100 (or a small number). For exports, add a dedicated export endpoint that streams or pages internally. Use per-endpoint caps where a bigger page is truly needed.
- **Acceptance check:** `?size=100000` on a normal list returns at most the cap. The overtime report export still returns all rows through the export path.

### N6. Employee Excel "overwrite punches" can lose data silently (this is U9, still open)
- **Where:** `API/service/attendance/AttendanceService.java` `overwritePunches` (~330–360).
- **Problem:** The method deletes the old punches, then calls `recordPunch` inside `catch (Exception) { log.error }`. A failed insert leaves the employee with no punches and the API still returns 201.
- **Fix:** Remove the swallowing `catch`. Let the exception roll back the `@Transactional` method so the delete is undone. Return a proper error.
- **Acceptance check:** Test: force the second insert to fail (for example an invalid time) and assert the original punches are still there and the response is 4xx.

### N7. Ad-hoc allowances now stored as EARNING
- **Where:** `API/service/salary/SalaryCalculationService.java:~885` and `mapToPreviewResponse` (~907–910).
- **Problem:** The fix for U4 changed ad-hoc allowance lines from `ALLOWANCE` to `EARNING`. As a side effect, `customAllowances` in the preview is always 0, two allowances with the same name overwrite each other (they are keyed by name), and `PayslipReportService.allowanceTotal` (`:258`) now ignores new runs. Old runs still have `ALLOWANCE` rows.
- **Fix:** Pick one representation. Keep `ALLOWANCE` as a line type and make every consumer (screens, PDF, abstract, preview) treat it as earning, or keep `EARNING` and migrate old rows and clean up the dead code. Key lines by id, not by name.
- **Acceptance check:** A run with two allowances of the same name shows both. Totals match between preview, run screen, payslip PDF and abstract, for an old run and a new run.

### N8. Performance log limits removed with no migration (A46 regression, see R4)

### N9. Authorization quietly widened
- **Where:** `@PreAuthorize("PAYROLL_SETTINGS:VIEW_ALL")` was removed from the job detail, machine, work grade, salary category and variable controllers (comment says "any authenticated user"). Machine assignment permission codes were swapped to `MACHINE_ASSIGNMENT:*` and `WORK_MANAGEMENT:*` in the same commits.
- **Problem:** This is outside the audit and nobody asked for it. Any logged-in user can now list these masters.
- **Fix:** Decide the intended permission per endpoint and write it down. Restore the checks, or use the new seeded codes with a migration that grants them to the right roles. Don't mix this into fix commits.
- **Acceptance check:** A user with no payroll-settings permission gets 403 on each of these lists.

### N10. Inline security check in the wrong layer
- **Where:** `API/service/salary/PayslipReportService.java` `renderPayslipPdfById` (~89–95).
- **Problem:** The check is in the service, hard-codes authority strings, assumes `auth.getName()` is the `empNo` (it is the email), and is skipped when `auth` is null.
- **Fix:** Move it to the controller's `@PreAuthorize` using the same helper as R1 below.
- **Acceptance check:** A `PAYSLIP:VIEW_OWN` user can fetch their own payslip PDF by id and gets 403 for someone else's.

## Medium

### N11. Password change kills the user's own session with no explanation
- **Where:** `API/service/auth/AuthService.java` `changePassword` (~482) bumps `sessionVersion`. `WEB/pages/Auth/ChangePassword/ChangePassword.tsx:~23` only shows a toast.
- **Effect:** The next request returns 401 and the user lands on a session-expired screen.
- **Fix:** Either return a fresh token from `changePassword`, or have the client log the user out cleanly with a message "Password changed, please sign in again".
- **Acceptance check:** Change password, see the message, sign in with the new password.

### N12. `/validate-pin` contract changed and device buckets are unbounded
- **Where:** `API/controller/auth/DeviceAuthController.java:33–38`, `AttendanceDeviceService` (~155, ~209).
- **Problem:** A wrong PIN used to return 200 `{valid:false}`; now it returns 401. Kiosk or mobile callers may not expect that. Rate-limit buckets are keyed by an attacker-chosen name and never expire. Successful attempts also use up tokens, so someone can lock a real kiosk out for 15 minutes. The error text says "1 minute" while the window is 15.
- **Fix:** Check what the kiosk service expects before changing the response. Key buckets by deviceId plus IP, cap the map size or use an expiring cache, count only failures, fix the message.
- **Acceptance check:** The kiosk still works with a correct PIN. 11 wrong PINs from one source are throttled and a legitimate device is not locked out.

### N13. Blanket generic message for IllegalArgument/IllegalState
- **Where:** `API/exception/GlobalExceptionHandler.java:341, 359`.
- **Problem:** About 61 deliberate user-facing messages (for example in `AttendanceImportService`, `ShiftRosterService`, `AuthService`) are now replaced with a generic message. No correlation reference is in the 400 body.
- **Fix:** Introduce a `BusinessException` (or reuse `ValidationException`) with a safe user message for the intentional cases. Keep the generic message only for the unexpected ones. Include the correlation reference.
- **Acceptance check:** Importing a bad attendance file shows the specific reason. An unexpected error still shows the generic message plus a reference.

### N14. Machine assignment response wrapped in `ApiResponse`
- **Where:** `API/controller/employee/EmpMachineAssignmentController.java` (`da1568d`).
- **Problem:** Every caller now has to read `.data`. `available-machines` still returns the raw `MasterMachine` entity.
- **Fix:** Confirm every client caller unwraps `.data` (`WEB/pages/Employee/MachineAssignment/MachineAssignment.tsx:55` does). Return a DTO instead of the entity.
- **Acceptance check:** All machine assignment screens load; no field leaks that the DTO doesn't intend.

### N15. Full-table scans in new validation code
- **Where:** `EmpMachineAssignmentService.assignMachine` (duplicate check) and `AttendanceRewardServiceImpl.validateReward` both call `repository.findAll()`; the first also throws an NPE when `effectiveFrom` is null.
- **Fix:** Add a repository query that filters by employee/date/shift (or category) in the database. Validate `effectiveFrom` is present first.
- **Acceptance check:** Test with null `effectiveFrom` returns 400. A large table does not load fully.

### N16. Computation notes are joined with no separator
- **Where:** `API/service/salary/SalaryCalculationService.java:~856` changed `String.join("\n", notes)` to `String.join("", notes)`.
- **Fix:** Restore the newline unless a design reason is documented.

### N17. Unrelated behaviour changes mixed into fix commits
- **Where:** `ViewEmployee.tsx` menu and permission restructuring; `PayrollRuns.tsx` server-paging plumbing, a gender/accommodation filter and a permission rename; the `emailExists` check removed from employee creation (`5879c0c`); the live search debounce removed from `LeaveReport.tsx`; the gender option value in `EarnedLeave.tsx` changed from id to name without confirming the API accepts it; the Effective-From date filter removed from `SalaryAssignment.tsx`; PayrollSettings permission strings rewritten across many pages.
- **Fix:** Review each one. Revert what wasn't intended, or re-submit it as a separate, explained change. Check the `emailExists` removal in particular: duplicate employee emails can now be created.
- **Acceptance check:** Each change has an owner and a reason in its commit message.

### N18. `.xls` accepted by API but removed from the client only
- **Where:** `AttendanceImportController.java:41–42` and `AttendanceImportService.java:58` (case-sensitive `endsWith`), while the client dropped `.xls`.
- **Fix:** Make the API check case-insensitive and reject `.xls` with a clear message. (This is A50, still open.)

### N19. Mobile controllers and work validation added with no tests
- **Where:** Commits `bffebe5`, `cf5cb92`, `fc3c489` (mobile controllers, `WorkValidationService`).
- **Fix:** Add service tests for the reconciliation rules at least.

### N20. Process: duplicate and misleading commits
- Duplicate: `bbd7e83` and `99b5f2d` (same message, same content).
- Message does not match the diff: `c255448` ("implement core EmployeeService", 1 file, +43/−13), `1cec3a8` ("add PromotionController", +2/−1), `c593c09`, `02468d5`, `1f70e84`, `514a719`; client `25d89a4`, `3b6816a`, `6860e79`, `7a05758`.
- Very large mixed commits: `8879fa3` (42 files, six migrations), `bb85b1d` (74 files), `4c92954` (56 files).
- Throwaway scripts `fix_*.js` committed in `a0e24e1` and `e38f168` (deleted later in `6cd9310`, but still in history).
- **Fix going forward:** One issue per commit/PR, a message that says what changed, no scratch files.

---

# Part 2 — Regressions (the fix made things worse)

### R1. VIEW_OWN checks compare the wrong identity (A13) [confirmed]
- **Where:** `SalaryPayslipController.java:48,108`, `SalaryYtdController:26,36,46`, `SalaryAssignmentController:41,60,68,75,82`, `SalaryPoiController:30`. They use `#empNo == authentication.name`.
- **Problem:** `authentication.name` is the login username, which is the employee's **email** (`EmployeeService.java:1280`). The list endpoint also forces `empNo = auth.getName()` (`SalaryPayslipController:~97`).
- **Effect:** Employees with only `VIEW_OWN` cannot see their own payslip, YTD or salary assignment, and the payslip list is empty.
- **Fix:** Use `authentication.principal.empNo` (see `PersonalFileReportController.java:31`). Better: add one small helper bean (for example `OwnershipGuard.isSelf(auth, empNo)`) and use it everywhere.
- **Still open from A13 (do these in the same PR):**
  - `/by-id/{payslipId}/pdf` (`SalaryPayslipController:71`) lets any `VIEW_OWN` user fetch any payslip. Check that the payslip belongs to the caller.
  - Loans (`SalaryLoanController:31,63`), IT declaration (`SalaryItDeclarationController:27–64`) and the `/all` endpoint have no per-employee check.
- **Acceptance check:** Test with a user who has `PAYSLIP:VIEW_OWN` only: sees own list and PDF, gets 403 for another `empNo`, and 403 for another employee's `payslipId`.

### R2. Signup is impossible (A34) [confirmed]
- **Where:** `API/dto/request/auth/SignupRequest.java:28`. The pattern has `(?=.*\\\\d)`. In a Java string that is the regex `\\d`, which means a literal backslash followed by `d`.
- **Fix:** Use `\\d` in the Java string. Then make **one** password policy: a single regex or `PasswordValidator` used by signup, change and reset DTOs, with the same rules shown in the client form. Currently `ChangePasswordRequest` and `ResetPasswordRequest` still use the old `[@$!%*?&]`-only pattern, `PasswordValidator` accepts any special character, and the client checks only length 8.
- **Acceptance check:** Test: `Abcdef1#` is accepted by all three flows and the client form. `abcdefgh`, `Abcdefgh`, `Abcdefg1` are rejected with the same messages everywhere.

### R3. All users share one rate-limit bucket (A32)
- **Where:** `API/controller/auth/AuthController.java:152–154` now returns only `request.getRemoteAddr()`.
- **Problem:** Behind Traefik/Coolify that is the proxy's IP, so login, register and reset limits are shared by the whole company. One person can lock everyone out.
- **Fix:** Configure `server.forward-headers-strategy=native` (or `framework`) and trust only the proxy, so `getRemoteAddr()` is the real client IP. Don't read `X-Forwarded-For` yourself.
- **Acceptance check:** In staging, two different clients get separate buckets.

### R4. Performance log limit removed (A46)
- **Where:** `PerformanceLogDTO` `@Size` removed and `EmpPerformanceLog` changed to `columnDefinition="TEXT"` (`da1568d`). No migration: `V2_082` still has `VARCHAR(255)` and `VARCHAR(1000)`.
- **Effect:** A long title or description now fails in the database with a 500 instead of a 400.
- **Fix:** Either restore the `@Size(max=255/1000)` and add the same limits to the client form, or add a migration that widens the columns *and* set matching limits in both places. Don't leave client and API with different limits.
- **Acceptance check:** 256-char title → clear 400 (or accepted, if the columns are widened). No 500.

---

# Part 3 — Partial fixes: finish these

Each row says what is already done and what is left.

## Salary and payroll

| ID | Done | Still to do |
|---|---|---|
| **P1 (A2)** Bonus double counting | Query now requires `pr.is_active = true` (`PayrollRunEntryRepository.java:37`) | Active runs that are not yet `PUBLISHED` (DRAFT/COMPUTED/APPROVED) are still summed into bonus. Filter to `PUBLISHED`. Add a test with a reverted and a rerun month. |
| **P2 (A3)** Payment distribution | Only `PUBLISHED` runs are listed (`PaymentDistributionServiceImpl.java:195`, `PayrollRunRepository.findDistinctPayMonths`) | `saveDistribution` still trusts the client's `paidAmount` and bank fields. Re-read amounts and bank details from the published run on the server. |
| **P3 (A8)** Food deduction | Engine picks one rule per category by accommodation and honours `deductOnPresent` (`SalaryCalculationService.java:~576–625`) | `AllowanceDeductionPreviewService` still uses its own matching, so preview ≠ payroll. Extract one shared rule-matching method. The accommodation matching (0/1/lookupId) is copy-pasted twice. `SalaryFoodDeductionTest` was not updated. |
| **P4 (A10)** Promotion | `@Valid`, `@NotBlank/@NotNull`, future-dated promotions saved as `PENDING` | **Nothing ever applies a PENDING promotion.** Add a scheduled job (or apply on the effective date) and a test. Until then future promotions are silently lost. |
| **P5 (A22)** Loans | Validated DTOs, repayment honours amount and date | Loans are still not in payroll deductions. N2 and N3 above. Add tests for manual repayment. |
| **P6 (A25)** Attendance reward | `validateReward` checks min ≤ max and overlap; `@DecimalMax` 365 | Engine still pays every matching rule and ignores `variableId`. The overlap check scans the whole table (N15) and treats touching ranges (0–1, 1–2) as overlapping. Rules with a null status are skipped. |
| **P7 (A39)** Calculation settings | `validateSettingData` (required fields, calculation-type whitelist, MONTHLY/DAILY cross-check) | The entity is still the request body and has no `@Valid`. Other salary types are not validated. The hard-coded strings duplicate the `CalculationType` enum, and `fromLabel` still defaults silently. Use a request DTO and the enum. |
| **P8 (A41)** Salary category | `@Valid`, `@NotBlank categoryName`, `@NotNull variableId` | No percentage cap (each ≤ 100, total ≤ 100), no duplicate-variable check, no check that the variable type is allowed. An empty structures list still wipes all rows — reject it. Add the same checks to the edit modal (`EditSalaryCategoryModal.tsx`). |
| **P9 (A42)** Rate multiplier | Type limited to Holiday/Overtime (case-normalised), multiplier must match a number pattern, duplicate check | `"0"` and `"0x"` pass the pattern; require > 0. Old bad rows are not migrated. The duplicate check for a global rule (no category) also matches category-specific rows and gives false 400s. The engine's `replaceAll` is unchanged. |
| **P10 (A43)** Cleared optional values | Removed `NullValuePropertyMappingStrategy.IGNORE` from the six update mappers (`MasterDataMapper.java`) | **Too broad.** Any field the client omits now nulls the column. Restore IGNORE and allow explicit clears only for the specific optional fields (efficiency, salary, `amtPerDay`), or send explicit nulls from the client. Recommendation `amtPerDay` was not addressed. Add tests for a partial update. |
| **P11 (U5)** PoI document link | Client uses the presigned `fileUrl`; the localhost URL is gone | `SalaryPoiService.toMap` (~121–131) still doesn't return `remarks`, so the Remarks column in `ReleasePoiDrawer.tsx:97` stays blank. |
| **P12 (U6)** IT declaration total | `ItApprovals.tsx:177` uses `record.totalDeclared` | `ItApprovals.tsx:270` (detail line) still adds `hraRentMonthly` once. Use `totalDeclared` there too. |
| **P13 (U21)** Salary assignment create | `variableAssignments` is always sent; amounts ≤ 0 are filtered | `AddSalaryAssignment.tsx:383` still treats `valueType` "FIXED" as a percentage. The API still trusts client-computed amounts — recompute on the server. |
| **P14 (U22)** Loan screens | `RecordLoan` sends `interestRate` | Branch is still `selectedEmp?.branchId \|\| 1` (remove the `1`). `Loans.tsx` still shows Create for `LOAN:VIEW_ALL`; the API needs `LOAN:CREATE`. Filters and summary cards are still page-only. |

## Security, auth and errors

| ID | Done | Still to do |
|---|---|---|
| **P15 (A14)** Stored documents | `AssetContentController` now needs `EMPLOYEE:VIEW_ALL/VIEW_OWN/UPDATE_OWN` | No ownership check: any `VIEW_OWN` user can read any key. `/files/refresh-url` (`FileUploadController:75`) is still `isAuthenticated()` and mints a URL for any key, bypassing the new check. Check the key belongs to the caller (or the caller has `VIEW_ALL`) in both. |
| **P16 (A16)** Public recruitment | Upload is validated (extension, magic bytes, size) | `GET /mobile/applications/my-status?email=` is still public and lists any email's applications. Require a token or a one-time link. The content type is still taken from the client. The "5 MB cap" comment is wrong (see A49). Check that `webp` photos are not rejected by the `DOCUMENT` profile. |
| **P17 (A18)** Kiosk lockout | Per-device rate limit, 401 on wrong PIN | N12 above. |
| **P18 (A21)** Internal messages | Storage, IllegalArgument/State and NoResource handlers no longer echo messages | `PayrollRunService.java:205,237` still store raw `e.getMessage()` per employee in run remarks. The 405 and 415 handlers echo the message. See N13 for the over-correction. |
| **P19 (A47)** Actuator / Swagger | Swagger is public only in the `dev` profile | `/actuator/**` still requires `hasAuthority("ADMIN")`, which is never granted. Grant a real authority or expose only health/info deliberately. |
| **P20 (A48)** Session cache | Dead `ActiveSessionExistsException` deleted | The cache TTL is still 30 minutes, the docs say 30 seconds. Eviction works on one instance only. Update the docs or the TTL. |
| **P21 (U10)** Reset-link 401 | The 401 handler skips URLs containing `/auth/` (`api.client.ts:141`) | The calls are `auth/forgot-password`, `auth/reset-password`, `auth/validate-reset-token`, `auth/change-password`, `auth/me` with **no leading slash**, so the substring `/auth/` does not match and a bad reset link still logs the user out. Match on a normalised path or an explicit allow-list. A real expired session on `/auth/logout` is now swallowed — handle that case. |
| **P22 (U30)** Permissions | Gender fallback ids mitigated in two screens | `permission.services.ts:12–27` still returns `[]` on any error, storing empty permissions on a network blip. `Payslips.tsx:128` still has the fake `"MALE"` ids. Password checks are still length 8 only. |
| **P23 (U38)** Client hygiene | Login `console.log` removed | Token is still in `localStorage`. No CSP header in `nginx.conf`. |

## HR, attendance, UI

| ID | Done | Still to do |
|---|---|---|
| **P24 (A23)** Employee status | Rules added in `EmployeeService.updateStatus` (`:637–676`) | Saves the raw string instead of the normalised value. A null status throws an NPE. Unknown values are accepted. The "DRAFT" check is case-sensitive (`:687`). Validate against an enum and normalise. |
| **P25 (A35)** Machine name | API now has `@Size(max=100)` | Client `AddEditMachine.tsx:186` still allows 200. Set the client max to 100. |
| **P26 (A37)** Machine duplicates | Duplicate check added | N15: full-table scan and null NPE. `available-machines` returns the entity. |
| **P27 (U8)** Branch 1 | Bulk punch no longer sends `branchId` | `ManualPunchAdmin.tsx:586` still sends `branchId: 1`. Omit it so the API uses the employee's branch. The `?? 1` at `BulkManualPunchAdmin.tsx:~202` is dead code — remove. |
| **P28 (U9)** Overwrite punches | `POST attendance/punch/overwrite`, transactional, night-shift OUT +1 day | N6: swallowed exceptions defeat the transaction. It still bypasses the manual-punch approval workflow (needs only `ATTENDANCE:APPLY`). |
| **P29 (U11)** Overtime report | Server-paged; `size: 5000` removed | Excel/PDF export, summary tiles and client-side filters still use only the loaded page (`filteredReport`, ~380–460). The effect re-numbers `sno` from 1 on every page (`~437–445`), overriding the server's number. The same pattern is copied into `LeaveReport.tsx`. Fix exports with an export endpoint (see N5). |
| **P30 (U15)** Approval filters | Leave approvals now work (`LeaveRequestResponseDTO` carries branch, division, designation, category, gender, accommodation) | `OvertimeResponse` still has no category/gender/accommodation, so OT-request rows vanish under those filters (`OvertimeApprovals.tsx:243–249`). `ResignationResponse` has no division/category/gender/accommodation, so `ResignationApprovals.tsx:478–506` hides every row. Add the fields to the DTOs, or hide the filters. |
| **P31 (U19)** Response shapes | Leave report is server-paged | `DeviceManagement.tsx:100–102` reads `currentPage`/`pageSize` from a Spring `Page` (API returns `number`/`size`). `LeaveCalendar.tsx:147–157` and `LeaveBalance.tsx:153` still use `Array.isArray(resp.data)` against `ApiResponse<Page>` and show nothing. `LeaveHistoryTable.tsx` is unchanged (no page/size, truncated at 20). |
| **P32 (U20)** Monthly summary | Now loads all rows, filters, counts and exports on the full set | `getMonthlyAttendanceSummaries` (`api.services.tsx:2640, 5602`) still swallows errors and returns `{status:false, data:[]}`, so a 401/500 shows "no records". Everything is held in memory — acceptable for now, note it. |
| **P33 (U26/U27/U32)** Uploads, validation rules, master lists | `.xls` removed from two client inputs; some server checks added; Company list loads up to 1,000 rows | Excel import has no size check. ID-proof still allows only jpeg/webp. `image/*` inputs are unchanged. Profile picture limit unchanged. Travel amount 0 and attendance-reward max not handled on the client. `Branch.tsx` still filters per page. Head-office uniqueness is still client-only. |
| **P34 (U14)** Ignored filters | Payslips list now pages (`Payslips.tsx:156–175`) | Still send params the API ignores: salary abstract (branch/division/designation/category), absenteeism `searchTerm`, payslips (gender/accommodation), bonus, overtime list, payment distribution (also `companyId`), allowance/deduction `payMonth`, earned leave, shift roster, grade assignment, device list `search`. For each: either add the param to the controller **and apply it in the query**, or remove the control from the client. `AllowanceDeductionController` already accepts gender and accommodation and can be the model. |

---

# Suggested order of work

1. **Today:** N1 (compile), N2 (migration), N4 (failing tests). Get CI green.
2. **This week:** R1 (identity), R2 (signup regex), R3 (proxy IP), R4, N3, N5, N6.
3. **Next:** P2, P4, P10, P15, P16, P21, then the P34 filters one screen at a time.
4. **Ongoing:** small commits, both sides of a contract in one PR. Unit tests come later.

When a fix is done, reply with: the ID, the commit hash, and a one-line note of how you checked it by hand. The reviewer will re-check against the acceptance check above.
