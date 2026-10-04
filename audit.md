# Frontend ↔ Backend Inconsistency Audit

**Date:** 2026-09-30
**Scope:** `ashok-payroll-client` (React/TS) vs `ashok-payroll-api` (Spring Boot), plus `ashok-payroll-mobile`. `old payroll/` excluded.
**Method:** Static read of both sides. A regex diff of client API calls against backend `@*Mapping` routes (531 client calls, 626 backend endpoints), then domain-by-domain contract review by five parallel read-only audits: route-level, HR/attendance, salary/reports, PayrollSettings masters, and auth/permissions/cross-cutting.
**Not done:** Nothing was run in a browser or against a live API. Items marked *(unv.)* were flagged as not fully verified. Line numbers are approximate.

**Path prefixes:** `API` = `ashok-payroll-api/src/main/java/com/jeevantech/payroll`, `WEB` = `ashok-payroll-client/src`.

## Summary

| Priority | API | UI |
|---|---|---|
| Critical | 1 | 0 |
| High | 18 | 16 |
| Medium | 16 | 14 |
| Low | 14 | 6 |

Suggested fix order:
1. **Payroll-amount defects:** A2–A8, U3, U4, U6.
2. **Security:** A13–A18.
3. **Blocked or lossy workflows:** A1, U1, U2, U7, A9, A11, A12.

---

# Part 1 — API findings (backend defects and gaps)

## Critical

**A1. Employee Excel import saves nothing.**
`EmployeeImportServiceImpl.confirmImport` (`API/service/employee/impl/EmployeeImportServiceImpl.java:400-416`) removes the token and returns "N employees imported successfully!". A code comment reads "In a full implementation, loop through validRows and call EmployeeService.createEmployee()". There is no persistence call.
- The client (`WEB/pages/Employee/AddEmployee/ExcelImportTab.tsx:134-141`) shows the success toast.
- `validateImport` accepts `99-99-9999` (shape-only date check) and enforces neither "DOB in the past" nor "DOJ not future". It doesn't check empNo length or master names.
- Pending-import tokens live in a per-instance map, so a restart or second node gives "Invalid or expired token".

## High

**A2. Bonus is inflated after reruns.** `PayrollRunEntryRepository.java:37` filters `pr.status != 'DELETED'`, a status that never exists, and has no `is_active` filter. Reverted and discarded run attempts are summed too. Used by `BonusCalculationServiceImpl` (~250).

**A3. Payment Distribution offers unpublished salary.** `PaymentDistributionServiceImpl.java:195` filters only `pr.is_active = true`, with no `PUBLISHED` check. `PayrollRunRepository.java:55` `findDistinctPayMonths` lists unpublished months too. `saveDistribution` (~470-510) trusts client-sent `paidAmount` and bank fields. Client saves as `PAID` at `WEB/pages/Salary/PaymentDistribution/PaymentDistribution.tsx:474-477`.

**A4. Recalled payslips leak back in.** `EmpPayslipRepository.java:28-40` and `:48` have no `isActive` filter. After a recall and republish: duplicate list rows, a 500 on the detail view (`SalaryPayslipService.get` uses an Optional lookup), and double-counted YTD (`SalaryYtdService.ytdForEmployee`).

**A5. Salary abstract puts allowance lines in the deduction columns.** `SalaryAbstractService.java:107` treats every non-`EARNING` line as a deduction (screen, PDF and CSV). `PayslipReportService.buildEarnings` (`:184`) lists only `EARNING` lines on the PDF slip.

**A6. Benefits Norms can't be versioned by effective date.** `BenefitsNormsRequest.java:77` has `@FutureOrPresent` on `effectiveFrom`, so editing a past-dated row returns 400. `BenefitsNormsService.java:57,68-71` rejects an existing name. The entity (`BenefitsNorms.java:50`) has `benefit_name unique=true`. Update overwrites in place and never sets `effectiveTo`. The resolver (`BenefitNormsResolver.java:47`, `findEffectiveFor`) and migration V2_076 expect multiple rows. **Effect:** a rate change is applied to back-dated months.

**A7. Salary category structure values saved with no value type.** `MasterSalaryCategoryRequest.SalaryStructureRequest` has no `valueType`. The engine (`SalaryCalculationService.java:746-756`) converts to a percentage only when `valueType == "PERCENTAGE"`, so a stored "40" pays ₹40. Applies to the fallback path used when the assignment has no per-employee variables. The client labels the field a percentage (`AddSalaryCategoryModal.tsx:196-206`). *(unv.: no `value_type` column found in migration V1_038.)*

**A8. Food deduction engine ignores accommodation and deduct-on-present.** `SalaryCalculationService.java:349-354,581-594` sums rate × days over every active rule for the category and never reads `accommodationProvided` or `deductOnPresent`. A Hostel rule and a PG rule in one category charge every employee both. The assignment preview (`AllowanceDeductionPreviewService.java:270-285`) picks a single rule, so preview and payroll disagree.

**A9. Travel deduction rules can't be edited.** The client PUT sends no `id` (`WEB/pages/PayrollSettings/Salary/TravelDeduction/Dialog/AddEditTravelDeduction.tsx:120-130`), the controller doesn't set it, and `TravelDeductionServiceImpl.validateKmRange` (`:58,94`) skips itself only when `dto.getId()` is non-null. Every edit fails with "overlaps with existing rule (Rule ID: itself)", including deactivation.

**A10. Promotion takes effect immediately.** `PromotionService.java:38-118` writes the new department, designation, salary category and managers into the live record whatever `effectiveDate` is. `PromotionRequestDTO` has no validation and the controller has no `@Valid`, so a null field causes an NPE and a 500. Status is hard-coded `APPROVED`.

**A11. Leave days are counted differently on each side.** `LeaveRequestService.java:441-463` ignores the client's `numberOfDays` and subtracts 0.5 for any non-`FULL` portion. `LeaveRequestDTO.isValidHalfDayLeave` rejects a single day with `FIRST_HALF`/`SECOND_HALF`. A 3-day request with the form's defaults is charged 2.0 days while the client shows 3. Both sides count calendar days and ignore holidays and week-offs *(unv. whether intended)*.

**A12. Earned-leave Calculate runs for all employees when the selection is empty.** `EarnedLeaveServiceImpl.calculatePayout` (~619) treats an empty or null `empNos` as "all employees for the year". See U12 for how the UI triggers it.

**A13. `VIEW_OWN` is not enforced per employee.** Payslips (list, get, PDF, by-id), loans, IT declaration, POI, YTD and salary assignment accept any `empNo`. No scope check in the services (`EmployeeScopeResolver` is used only by `EmployeeService`). *(unv.: whether any role is seeded with `VIEW_OWN` and without `VIEW_ALL`.)*

**A14. Any logged-in user can read any stored document.** `AssetContentController.java:58` (`GET /api/v1/assets/content?key=`) and `FileUploadController.java:70-84` (`POST /files/refresh-url`) have no permission or ownership check. The UI gates employee documents behind `EMPLOYEE:VIEW_DETAIL`. *(unv.: whether object keys are guessable.)*

**A15. Logout, password change and reset don't revoke tokens.** `AuthService.java:384-392` (`logout`), `~444` (`changePassword`) and `~528` (`resetPassword`) don't bump `sessionVersion`. Access tokens last 24h (`application.yml`, `expiration-ms: 86400000`). Same issue as `docs/one-active-session-review.md` H1/H4, still open.

**A16. Public recruitment upload skips file validation.** `MobileApplicationController.java:42-59` (permitAll) calls `fileStorageService.uploadFile` directly, with no `FileValidationService`, and keeps the client-supplied extension and content type. `GET /api/v1/mobile/applications/my-status?email=` is also public and returns applications for any email.

**A17. Diagnostic endpoint dumps sensitive data.** `GET /api/diagnostic/debug` (`DiagnosticController.java`) returns `findAll()` of permissions, auth users (including password hashes) and employees, guarded only by `PAYROLL_SETTINGS:VIEW_ALL`. Not used by the client.

**A18. Kiosk device auth has no lockout or rate limit.** `/api/v1/device-auth/**` is permitAll (`SecurityConfig.java:100`). `AttendanceDeviceService.validatePin` (`:205-217`) checks a 6-digit PIN by sequential `deviceId` with no lockout, and `deviceLogin` (`~150-177`) has none either.

**A19. Framework errors return 500 instead of 400.** `GlobalExceptionHandler.java` has no handlers for `HttpMessageNotReadableException`, `MethodArgumentTypeMismatchException`, `MissingServletRequestParameterException`, `HttpRequestMethodNotSupportedException`, `HttpMediaTypeNotSupportedException`, `MaxUploadSizeExceededException`, `ConstraintViolationException` or `DateTimeParseException`. All fall to the catch-all (line ~372) as "Something went wrong". Malformed JSON, a bad date param or an oversize upload is reported as a server error. `handleDataIntegrityViolationException` (`:112`) reports every violation as 409 "Value already exists".

## Medium

**A20. Validation detail is hidden.** The handler returns `message: "Validation failed"` with detail only in `errors[]` (`GlobalExceptionHandler.java:265-289`); most of the ~578 client call sites read only `message`. `SalaryCalculationRequest.payMonth` has no `@Pattern` (unlike `PayrollRunRequest`).

**A21. Internal detail reaches users** (against the project's user-safe-error rule).
- `FileStorageService.java:79,102` echoes storage exception text.
- The `IllegalStateException`/`IllegalArgumentException` handlers (`:344`, `~318`) echo messages, e.g. `PersonalFileLabels.java:64` and `PersonalFileReportService.java:317` (bundle/font paths).
- The `NoResourceFoundException` handler echoes `ex.getMessage()`.
- `EmpMachineAssignmentController.java` (~26-53) returns 500 with `Error: <message> | Cause: …`.
- Payroll `failRun` stores raw `e.getMessage()` in `remarks`.
- Bulk-export failure remarks show raw exception text.

**A22. Loans.**
- Not wired into payroll deductions (`SalaryLoanService.java:22-27`).
- `recordManualRepayment` ignores the client's amount for `PRE_PAYMENT`/`FULL_CLOSURE` and ignores `paymentDate`.
- `SalaryLoanController.create` and `manualRepayment` take raw `Map` bodies with no `@Valid`, so bad input gives an NPE/500.

**A23. Employee status can be set to anything.** `EmployeeService.updateStatus` (`:589-595`) just sets the string, so an exited employee can be reactivated without reversing exit data, or a draft with an incomplete profile activated. The rules exist only in the client.

**A24. Validation groups may skip default constraints** *(unv. at runtime)*. `FullSave`/`DraftSave` (`ValidationGroups.java:52,59`) don't extend `Default`, so `@Past` on DOB, `@PastOrPresent` on DOJ and pincode/education-year ranges may not run for API/import callers.

**A25. Attendance reward has no min ≤ max or overlap validation.** The engine (`SalaryCalculationService.java:603-607`) pays every matching rule (overlaps pay twice) and ignores `variableId`. Values above 999.99 overflow `decimal(5,2)` and give a 500.

**A26. Overtime multiplier ignores salary category.** `OvertimeService.java:119-127,483` takes the first active "Overtime" row (`findBySalaryCategoryAndStatus(...).get(0)`). Holiday multipliers are keyed by category. The client requires a category.

**A27. Manual attendance report invents a status.** `ManualAttendanceReportRepository.java:23` uses `COALESCE(ds.status,'PRESENT')`.

**A28. Allowance/deduction report caps rule-calculated variables at 5,000 rows,** so totals under-count (`AllowanceDeductionReportServiceImpl`).

**A29. Filters the backend ignores** (client sends them, backend accepts no such param). Full list in Part 2, U14.

**A30. Permission codes disagree between UI and API.**
- UI honours codes the backend never checks: `EXIT_PROCESS:APPLY`, `EXIT_PROCESS:VIEW_OWN`, `SALARY_AUDIT:VIEW_ALL`, `SALARY_INCREMENT:CREATE`, `SALARY:VIEW_ALL`, `LEAVE_BALANCE:*`.
- Backend requires codes that are never seeded: `RECRUITMENT:VIEW|EDIT|DELETE`, `WORKER:VIEW_ALL`, `SALARY_ASSIGNMENT:EDIT`.
- Wrong-permission gates:
  - Leave balance needs `LEAVE:VIEW_ALL` (`LeaveManagementController.java:170-171`) but the page opens for `VIEW_OWN`.
  - Benefits Norms POST/DELETE need `PAYROLL_SETTINGS:VIEW_ALL` (`BenefitsNormsController.java:56,233`).
  - IT declaration reject needs `SALARY_ASSIGNMENT:APPROVE` while approve also accepts `IT_DECLARATION:APPROVE`.
  - Regenerate personal file needs `EMPLOYEE:UPDATE` (`PersonalFileReportController.java:84`) but the UI gates on `EMPLOYEE:EXPORT`.
  - `salary/assignment/audit` and `/increment` UI routes use codes the controller doesn't check (`SalaryAssignmentController.java:74-75,94`).
  - `EmployeeExitController.java:97-108` accepts only `VIEW_ALL`/`VIEW_OWN`, while the UI route opens for scoped views.
  - `authentication.name` (username) is compared to `empNo` in `EmployeeExitController.java:42-43` *(unv.)*.
- `USER_MANAGEMENT:*` and `ROLE_MANAGEMENT:*` are seeded (V2_120), but code still uses `WEBSITE_SETTINGS:*`, so the role matrix shows toggles that do nothing.

**A31. `/api/v1/auth/**` is fully permitAll** (`SecurityConfig.java:99`), including `/me`, `/logout` and `/change-password`. With an expired token these fail in the service (404 or a service error) instead of returning 401.

**A32. Rate limits trust `X-Forwarded-For`** (`AuthController.java:153-158`) and can be spoofed unless the proxy strips it *(unv.)*.

**A33. CORS doesn't expose `x-correlation-id` or `Retry-After`** (`SecurityConfig.java:77`). The client's "(Ref: …)" is never appended for non-500 errors.

**A34. Password policy has three variants.** The client checks only `min: 8`. DTO regexes accept only `@$!%*?&` as specials. `PasswordValidator` accepts any special character. `Abcdef1#` passes the client and fails the DTO regex with a generic 400.

**A35. Master search endpoints:** `machineName` is `length=100` in the entity but the client allows 200 (`MachineRequest` has only `@NotBlank`), causing a 500.

**A36. Backend features with no UI.**
- Payslip publish and compose (`POST /salary/payslips`, `PUT /salary/payslips/{id}/publish`).
- Attendance sync, automation and monthly-consolidate triggers.
- `GET salary/it-statement*` and `salary/ytd/{pf,export,summary}`.
- Leave report/date-range/upcoming endpoints.
- Master-data deletes.
- The whole `/api/v1/mobile/*` recruitment API (~25 routes), with no working consumer.
- Cache admin (`/api/admin/cache/*`, undocumented).
- `POST users/{}/unlock-otp` and `employees/{}/unlock-otp`.

**A37. Machine assignment allows duplicates** for the same employee, date and shift (`EmpMachineAssignmentService.java:536-570`). Its endpoints return raw lists/maps and the `MasterMachine` entity, not `ApiResponse`.

**A38. Reports.** Assigned rows are keyed `empNo_varName` and overwrite duplicates *(unv.)*. The current-salary Total can differ from its component columns for grade-only employees. Work Validation assignments are keyed by `effectiveFrom` only.

## Medium — PayrollSettings masters

**A39. Salary Calculation Settings has no validation.** `MasterSalaryCalculationSettingController` uses the entity as request and response body. `salaryType` is a free string. `CalculationType.fromLabel` maps any unknown string to `ACTUAL_MONTH_DAYS`, so a typo silently changes the payroll denominator. The backend doesn't check that the calculation type matches the salary type.

**A40. A stale setting overrides the category's salary type.** `SalaryCalculationService.java:496-506` prefers `setting.salaryType`. Editing a category's type later never syncs the setting.

**A41. Salary category create/update has no `@Valid`.** A null name or `variableId` gives a 500. No total-percentage cap, duplicates accepted, deduction/incentive variables accepted, and an empty structures array wipes all rows.

**A42. Rate Multiplier is free text.** `salaryCategory` and `multiplier` are only `@NotBlank`. Engine matching is case-sensitive (`"Holiday"`, `"Overtime"`), so an API-created "holiday" is ignored. `replaceAll("[^0-9.]","")` turns "-2" into 2. Duplicate active rows resolve in undefined order.

**A43. Cleared optional values can't be cleared.** `MasterDataMapper.java:14-15` uses `NullValuePropertyMappingStrategy.IGNORE`, affecting work grade efficiency/salary, machine, and (unv.) recommendation `amtPerDay`.

**A44. Master Variable name/type can be changed via API with no in-use check.** Deactivating isn't blocked when food, travel, reward rules or assignments use it. `enforceTypeConstraints` silently resets flags.

**A45. Travel assign exclusion includes employees on soft-deleted rules,** so they can never be reassigned (`EmpTravelDeductionAssignmentRepository.java:44-45`, `EmpMasterRepository.java:195`).

## Low

**A46.** Leave type max consecutive days: backend `@Min(1)`; performance log title/description limits are 255/1000 on the API and unbounded on the client.
**A47.** `/actuator/**` requires `hasAuthority("ADMIN")`, which is never granted; Swagger (`/swagger-ui/**`, `/v3/api-docs/**`) is public in every environment.
**A48.** `ActiveSessionExistsException` is dead code; docs claim a 30s session-version cache but `CacheConfig.java:55` sets 30 minutes.
**A49.** Upload limits conflict: multipart 5MB/10MB, `FileValidationService` default 10MB (unreachable), nginx `client_max_body_size 20M`, template says 10MB.
**A50.** Attendance import extension check is case-sensitive (`AttendanceImportController.java:37`, `AttendanceImportService.java:58`); `.xls` is not supported (only `XSSFWorkbook`).
**A51.** `sortBy` goes straight into `Sort.by()` (invalid name gives a 500); page-size caps are inconsistent across master searches.
**A52.** Server accepts values the client restricts: company phone (20 chars vs 10 digits), IFSC/account-number format, work grade required fields and ranges, `AttendanceDecideService` `decidedStatus`.
**A53.** Routing/naming inconsistencies: RPC-style routes beside REST (`getAllAccessRoles`, `insertAccessRole`, `updateAccessRole`, `deleteAccessRole`, `getAllRolesPermissions`, `/uploadFile`); singular/plural (`/employee` vs `/employees`, `/permission` vs `/permissions`); PATCH vs PUT vs POST for status and approve; `helpers/{}/certificate` accepts POST and PUT; finalize exists as PUT and POST.
**A54.** Job Detail `description` is accepted/returned but never used by the UI. Work Grade/Machine/Job Detail DELETE are hard deletes; Travel delete is soft. None has a UI button.
**A55.** Docs drift: `ashok-payroll-api/README.md:780-782` says 1h access tokens (actual 24h/7d); `:689` shows `/uploads/kyc/…` paths (actual object-store keys); `V2_114` refers to a non-existent `permissions.ts`.
**A56.** Config drift: `deployment/staging.env` used a legacy staging host instead of `stagingaskpr.enjev.com` / `stagingaskprapi.enjev.com` (resolved: now canonical); `Dockerfile` `SERVER_PORT=80` vs `APP_PORT=8080`; image name mismatch (`payroll-react` vs `ashok_payroll_react`); pre-Coolify docker-compose/nginx files still present.
**A57.** JVM timezone comes only from `/etc/localtime` and a `TZ` env var (no `-Duser.timezone`) *(unv.)*.

---

# Part 2 — UI findings (frontend defects)

## High

**U1. PoI upload always fails.** `WEB/services/api.services.tsx:~6103` posts to `salary/poi/upload`. Backend route is `POST /api/v1/salary/poi` (`SalaryPoiController.java:47`). Used from `WEB/pages/Profile/ReleasePoiDrawer.tsx:60`.

**U2. "Reset device password" always errors.** `api.services.tsx:6304` calls `POST attendance-devices/{id}/reset-password`. `AttendanceDeviceController` has no such route (used from `DeviceManagement.tsx:164`). *(unv.: `PUT /{deviceId}` with `password` might be the intended route.)*

**U3. Salary Assignment list shows ₹0.** `WEB/pages/Salary/Salary/ViewSalaryAssignment/SalaryAssignment.tsx:164` reads `emp.basicSalary` (shown at `:275`, `:404`). `SalaryAssignmentResponse` returns `totalSalary`. The approvals page reads it correctly.

**U4. Allowances appear under Deductions.** `SalaryCalculationService.java:853` writes `lineType = "ALLOWANCE"`. `PayrollRuns.tsx:1284` shows only `EARNING` as earnings; `:1305` puts `DEDUCTION || ALLOWANCE` in the red list. `Payslips.tsx:528` drops `ALLOWANCE` lines from the earnings table. Total Gross includes them, so the list doesn't add up.

**U5. PoI document link is broken.** `WEB/pages/Salary/ItPoi/ItApprovals.tsx:221,300` opens hard-coded `http://localhost:8080/api/v1/salary/poi/files/${record.fileName}`. The API returns a presigned `fileUrl` and no `fileName`; no `/poi/files` endpoint exists. `remarks` isn't returned either, so the Remarks column (`ReleasePoiDrawer.tsx:98`) is always blank.

**U6. IT declaration total is wrong.** `ItApprovals.tsx:177,270` adds `hraRentMonthly` once. The backend `totalDeclared` uses `hraRentMonthly × 12` and is returned but ignored.

**U7. Payroll runs have no Discard or Unapprove trigger.** `PayrollRuns.tsx` calls `setConfirmAction` only for approve, publish and revert (`:587,602,616,1109-1130`); the discard/unapprove branches (`:453-456,1399-1452`) are unreachable. A bad COMPUTED run blocks its month (`PayrollRunService.java:109`). `getRunAudit`/`getRunAttempts` are unused. The Revert tooltip (`:610`) says "deletes payslips" but the backend deactivates and retains them.

**U8. Machine-punch entry hard-codes `branchId: 1`.** `ManualPunchAdmin.tsx:571`; `BulkManualPunchAdmin.tsx:~251` uses `emp?.branchId || 1`. Punches are booked to branch 1 or fail.

**U9. "Overwrite punches" isn't atomic.** `EmployeeAttendanceDetails.tsx:362-400` and `AttendanceCalendar.tsx:~150-180` delete all punches one by one, then POST IN/OUT. A later failure loses data. OUT is stamped on the same date even for night shifts. It bypasses the manual-punch approval workflow (backend needs only `ATTENDANCE:APPLY`/`DELETE`, `AttendanceController.java:76-92`).

**U10. Password-reset and OTP-resend 401s force a logout.** The interceptor (`WEB/services/api.client.ts:139-166`) exempts only `/auth/login` and `/auth/verify-2fa`. A bad reset link (`AuthService.java:534,539`) or expired OTP step (`:266,275,293`) returns 401 and triggers "Token Expired Logging you out" and a reload, losing the real message.

**U11. Overtime report silently truncated to 100 rows.** `OvertimeReport.tsx:238` sends `size: 5000`; `PaginationConfig.java:11,22` clamps to 100. No paging or warning. *(unv.: `Employee.tsx:396`, `BulkManualPunchAdmin.tsx:168`, `MonthlySummary.tsx:249` use similar large sizes.)*

**U12. Earned-leave selection spans pages.** `EarnedLeave.tsx:266-281`: `selectedRowKeys` persists across pages but `selectedEmpNos` derives from the current page's `records`. Select rows on page 1, go to page 2, click Calculate, and it runs for everyone (A12). Reset has a guard; Calculate doesn't.

**U13. Leave form defaults are wrong.** `ApplyLeaveForm.tsx:232-357,460-480` defaults to `FIRST_HALF`/`SECOND_HALF`; `FULL` is never offered. See A11.

**U14. Filters sent but silently ignored by the backend.**

| Screen | Ignored params |
|---|---|
| Salary abstract (`SalaryAbstract.tsx:146,162`) | branch, division, designation, category (`groupBy` hard-coded) |
| Absenteeism (`AbsenteeismReport.tsx:136,189`) | `searchTerm` |
| Payslips (`Payslips.tsx:156-165`) | gender, accommodation; `size:100`, no paging |
| Bonus list (`BonusCalculation.tsx:236`) | gender, accommodation |
| Overtime list (`OvertimePayment.tsx:281-282`) | gender, accommodationId |
| Payment distribution (`PaymentDistribution.tsx:~285`) | gender, accommodationId; history ignores `companyId` |
| Allowance/deduction assignments (`AllowanceAndDeduction.tsx:171`) | `payMonth` |
| Earned leave (`EarnedLeave.tsx:215-224`) | division, designation, gender, accommodation |
| Shift roster (`ShiftRoster.tsx:156-157`) | gender, accommodationId |
| Grade assignment (`GradeAssignment.tsx:120-124`) | salaryCategoryId, gender, accommodationId |
| Device list (`api.services.tsx:6238-6246`) | `search` |

**U15. Approval screens filter on fields the API doesn't return, hiding every row.**
- Leave approvals (`LeaveApprovals.tsx:~309-334`): branch, division, designation, category, gender, accommodation.
- Overtime approvals (`OvertimeApprovals.tsx:~215-240`): category, gender, accommodation.
- Resignation approvals (`ResignationApprovals.tsx:452-482`): division, category, gender, accommodation.

**U16. Work Validation "Assigned – Absent" always returns no rows.** `WorkValidationReport.tsx:156` hard-codes `includeAbsent:false` (option at `:682`); the backend filters out no-attendance rows unless it's true.

**U17. "Export all matching" exports a wider set than shown.** `Employee.tsx:386-423` (`fetchFilteredEmpNos`) and the personal-file bulk export omit gender and accommodation, though the table applies them (`:295-320`). The modal count shows the filtered total.

## Medium

**U18. Error messages get lost.**
- About 424 service methods do `throw error.response?.data?.message || "…"` (a bare string). Callers reading `.message` get `undefined` and show a fallback.
  - Examples: `LeaveApprovals.tsx:~470`, `LeaveHistoryTable.tsx:177,241`, `EarnedLeave.tsx:241-329`, `ApplyOvertime.tsx:129`, `OvertimeHistory.tsx:167,207`, `DeviceManagement.tsx:109,149`, `Shift.tsx:99`, `ShiftRoster.tsx:180,238`, `UnregisteredPunches.tsx:120-256`, `ResignationApprovals.tsx:598,622`.
  - Loan screens, Loans/RecordLoan and RecordManualPayment, have the same problem.
- Validation `errors[]` objects render as "[object Object]" or throw (`AddEditBenefitsNorm.tsx:103-105`, `AddEmployee.tsx:2074-2076`, `BankModal.tsx:174-177`).
- Blob (download) errors lose their message (`downloadPayslipPdf` ~5818, `downloadSalaryAbstract` ~5680, absenteeism PDF export).
- Empty catch in `MachineAssignment.tsx:~277-296` (`handleSavePerformance`).
- `Promotion.tsx:240-296` always shows "Failed to save promotion".

**U19. Response-shape mismatches.**
- Device list reads `data.currentPage` from a Spring `Page` (`DeviceManagement.tsx:~98`), so it always shows page 1.
- `LeaveCalendar.tsx:150-160` and `LeaveBalance.tsx:154-158` check `Array.isArray(resp.data)`, so the employee's own leaves and the balance history never show.
- `LeaveHistoryTable.tsx:~145` and `LeaveReport.tsx:~197` send no page/size, so rows beyond 20 are dropped and the report tiles cover 20 rows.

**U20. Monthly summary filters, counts and export cover one page of 10.** `MonthlySummary.tsx:~308-440,506-515`: filters run client-side on that page, the finalized/draft counts are per-page, and the export decides scope from the page. Errors in `getMonthlyAttendanceSummaries`/`getRangeSummary` become "no records" (services ~5515-5525).

**U21. Salary assignment create can 400.** `AddSalaryAssignment.tsx:562-573` and `AddSalaryIncrement.tsx:410-418` omit `variableAssignments` when the category has none (backend `@NotNull`) and send `|| 0` for zero/blank variables (backend requires `calculatedAmount > 0`, `SalaryAssignmentService.java:366-380`). The backend trusts client-computed amounts. `AddSalaryAssignment.tsx:383` treats `valueType` "FIXED" as a percentage *(unv. that FIXED values exist)*.

**U22. Loans.**
- `RecordLoan.tsx:90` hard-codes `branchId: 1` and never sends `interestRate`.
- `RecordManualPayment.tsx:55` finds the loan in the first 50 only.
- `Loans.tsx:83` shows Create to `LOAN:VIEW_ALL` holders but the API needs `LOAN:CREATE`.
- Filters and summary cards use the loaded page only (`:145,153`).

**U23. Payroll runs screen.** `PayrollRuns.tsx:~21,~73` lacks `FAILED`/`DISCARDED` in the type and colours. Approve is shown to the run's creator though the 2-person rule rejects it (`PayrollRunService.java:311`).

**U24. Promotion with salary changes the category immediately and then navigates to the increment screen.** If the user abandons it, the category and the salary assignment diverge.

**U25. NEFT PDF rows don't add to the total.** `DownloadNeftPdfModal.tsx:344,357,449` rounds each row but the total is `round(sum of unrounded)`. Employees without a bank account appear with a blank account number.

**U26. File-type and size mismatches.**
- Excel import accepts `.xls` (`ExcelImportTab.tsx:315`, `ImportAttendanceModal.tsx:160`); the backend supports only `.xlsx`. `ExcelImportTab` has no size check.
- ID-proof input allows only jpeg/webp (`AddEmployee.tsx:5194,5241`) though the backend allows png.
- Other inputs use `image/*` (`AddEmployee.tsx:5673`, `ViewEmployee.tsx:1835`, `PhotoCaptureModal.tsx:83`), letting through gif/bmp/heic/svg that the server rejects.
- Client size limits vary: 5MB in most places, 2MB for profile pictures (`ViewEmployee.tsx:812`), none for Excel imports.

**U27. Client vs backend validation rules.**
- Leave type max consecutive days: client allows 0, backend `@Min(1)`.
- Performance log title/description: no client limit, API 255/1000.
- Travel deduction amount: client allows 0, backend rejects.
- Attendance reward: no client max.
- Salary category edit skips checks that Add performs (`EditSalaryCategoryModal.tsx:~168`).
- Leave type code/name lengths, and hidden carry-forward/encash fields still submitted.

**U28. Rules that exist only in the client.** 15-year minimum age, empNo 4–10 digits, company code alphanumeric, and employee status-transition checks (`ViewEmployee.tsx:~129-160`).

**U29. Silent no-ops.** DOB edit shows success but is dropped for non-draft employees (`EmployeeService.java:606-609`). Leave balance "Initialize" (`LeaveBalance.tsx:~190-200`) shows success even if every call failed.

**U30. Permissions/password fetch behaviour.**
- `permission.services.ts:12-27` returns `[]` on any error, so a network blip stores empty permissions and sends the user to `/unauthorized`.
- `config.json` `permissionsRequired: false` bypasses every UI check.
- Change/reset password checks only length ≥ 8 (see A34).
- Gender fallback ids like `"MALE"` (`Payslips.tsx:123-125`, `BonusCalculation.tsx:202-211`, `SalaryAssignmentApprovals.tsx:285-287`) never match real lookup ids (integers, values `Male/Female/Other`).

**U31. Report state.** Absenteeism, Automatic and Manual reports page and export from live dropdown/date state, not the applied filters, so the PDF header can disagree with the rows.

**U32. Master lists filter client-side per page.** Company (`Company.tsx:110-155`) and Branch (`Branch.tsx:140-193`) status/company/head-office filters apply only to the returned page. Totals and counts are wrong. Head-office uniqueness is checked only in the client.

**U33. Mobile app doesn't compile and makes no backend calls.**
- `src/services/api.service.tsx` has `export constApiService`.
- `config/config.ts` declares an unexported `BASE_API_URL`, but `api.client.ts` imports `API_BASE_URL` from a wrong path.
- It uses `localStorage`, `window.location` and an undeclared `toastService`.
- `app.json` still has slug `expo_init_temp`.

## Low

**U34. Dead client code (~15 functions, no backend route, no caller):** `getMainNavAccess`, `getAllSalary`, `kycTypes`, `masterData/{type}`, `designations`, `designations/search`, `skills/search`, `getAllRoles`, `insertRole`, `processPayroll`, `getDeviceLogs`, company/branch DELETE, salary `revision`/`adjustments` (a migration exists but no controller), and `getAssignmentHistory` (defined twice).

**U35. Hard-coded fallbacks.** Worker category `2` (`GradeAssignment.tsx:~215`), `user.email` as employee number (`ApplyLeaveForm.tsx:~215`).

**U36. Cosmetic and formatting.**
- `toProperCase` turns "HRA" into "Hra".
- Unregistered-punch label reads non-existent `firstName`/`lastName` and shows "EMP - undefined" (`UnregisteredPunches.tsx:~170-176`).
- Money formatting shows 0–3 decimals (`toLocaleString()` without fixed digits); 7 call sites use the browser locale while 49 use `en-IN`.
- `WorkerGradePromotion.tsx:534` uses UTC `toISOString()` for optimistic times (5.5h off).

**U37. Overnight overtime is rejected on both sides** (`ApplyOvertime.tsx:~168-180`, `OvertimeService.java:105-108`).

**U38. Security hygiene.** Token in `localStorage` (`api.client.ts:101`, `Login.tsx:128`); `Login.tsx:132` `console.log`s the login user info; no CSP header in `ashok-payroll-client/nginx.conf`.

**U39. Client comment in `api.client.ts:5-6` gives the UI host (`stagingaskpr.enjev.com`) as the API base;** the API host is `stagingaskprapi.enjev.com`. The client README claims TypeScript 4.9.5 / Node 16 (actual TS ^5.9.3, Node 22).

---

# Part 3 — Checked and found consistent

- Payroll run create/approve/publish/revert/discard/unapprove payloads and paths match the DTOs; eligibility `empIds` binding and preview fields match.
- Pay month `YYYY-MM` across payroll runs, allowance/deduction, bonus and overtime (overtime month 1–12); holiday month conversion and April financial-year boundary.
- Payslip PDF path and `Accept` header; `Content-Disposition` is exposed by CORS.
- Manual punch request/approval DTOs and paging; overtime request/approval DTOs; shift master DTOs (HH:mm, `workDurationMins`).
- Attendance import request/response shape; monthly-summary endpoints and finalize payload; settlement net-amount formula; worker promotion salary math.
- Bonus Master, Shift search, Recommendation, Permission Settings: fields, ranges and params.
- Master-screen pagination shapes and status 1/0; variable type enum 0/1/2.
- `SESSION_INVALIDATED` response contract; role names (`SUPER_ADMIN`, `ADMIN`); the old `/files/**` permitAll bypass is closed; no duplicate routes across controllers.

# Appendix — How the route diff was verified

The regex diff produced 25 client calls with no matching route. Of these, 4 were false positives (`master/common-lookup`, `master/edu-tree`, `employees/{}/relieving-order/download`, `attendance/import`), 2 are live and broken (U1, U2), and 19 are dead client code (U34, plus salary revision/adjustments/history and `processPayroll`). Of 126 backend endpoints not referenced by the web client, several are regex artifacts (multi-line calls, `consumes=multipart`), some are used by external consumers (kiosk `attendance/punch/face` via `InternalApiKeyFilter`, `device-auth/**`, public `mobile/jobs` and `mobile/applications`), and the rest are the "no UI" list in A36.

*Secrets:* no hard-coded credentials were found in the reviewed files. `ashok-payroll-api/.env` is git-ignored and was not read. `local_gitsetup.md` at the repo root holds plaintext tokens and was not opened; it should stay out of version control.
