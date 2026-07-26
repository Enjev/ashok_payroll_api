# Audit Fixes — payroll-api-v1 (Backend)

**Scope:** Spring Boot 3 / Java codebase  
**Project:** `payroll-api-v1`

---

## Task 2 — Fix `PromotionServiceImpl` Raw Exceptions (Critical)

**File:** `src/main/java/com/jeevantech/payroll/service/impl/PromotionServiceImpl.java`

**Changes:**
- `throw new RuntimeException("Employee not found...")` → `throw new EmployeeNotFoundException(request.getEmpNo(), "empNo")`
- `throw new RuntimeException("Job detail not found...")` → `throw new ResourceNotFoundException("JobDetail", "empNo", request.getEmpNo())`
- Three `.orElse(null)` lookup fetches → `.orElseThrow(() -> new ResourceNotFoundException("Lookup", "id", id))`

---

## Task 3 — Remove Repository Injection from EmployeeController (High)

**Files edited (2):**
- `controller/EmployeeController.java` — Removed `private final AuthUserRepository authUserRepository` field and import; replaced inline resolution logic in `getMySubordinates` with `employeeService.getSubordinatesByPrincipalUsername(username)`
- `service/EmployeeService.java` — Added new method `getSubordinatesByPrincipalUsername(String username)` that performs the `authUserRepository` lookup + `getSubordinates` delegation

---

## Task 4 — Fix MasterDataController BankService Injection (High)

**File:** `controller/MasterDataController.java`

**Change:** Replaced fully-qualified inline type `com.jeevantech.payroll.service.BankService` with short name `BankService`; added `import com.jeevantech.payroll.service.BankService`.

---

## Task 5 — Fix Non-Standard Authority Strings (High)

**Files edited (3):**

| File | Old | New |
|------|-----|-----|
| `PromotionController.java` | `'EMPLOYEE:EDIT'` | `'EMPLOYEE:UPDATE'` |
| `PromotionController.java` | `'EMPLOYEE:VIEW'` | `'EMPLOYEE:VIEW_OWN'` |
| `MasterDataController.java` | `'VIEW_MASTERS', 'MANAGE_MASTERS'` | `'MASTER:VIEW_ALL', 'MASTER:CREATE', 'MASTER:UPDATE', 'MASTER:DELETE'` |
| `EmployeeController.java` | removed `'APPROVE_PERMISSION'` | (legacy duplicate of `'PERMISSION:APPROVE'`) |

---

## Task 6 — Add Global Fallback to GlobalExceptionHandler (High)

**File:** `exception/GlobalExceptionHandler.java`

**Change:** Added `@ExceptionHandler(Exception.class)` fallback handler that:
- Logs `request.getRequestURI()` and exception message (no `printStackTrace`)
- Returns sanitized message: `"An unexpected error occurred. Please try again later."`
- Returns `HTTP 500` with `ErrorResponse` body

---

## Task 14 — Fix MasterDataService Magic Boolean Default (Medium)

**File:** `service/MasterDataService.java`

**Changes:**
- Added `private static final boolean DEFAULT_ACTIVE_STATUS = true;`
- Replaced magic `true` literal with constant: `request.getIsActive() != null ? request.getIsActive() : DEFAULT_ACTIVE_STATUS`

---

## Task 15 — Extract PagedResponse DTO (Medium)

**Files edited (2):**
- `controller/EmployeeController.java` — `searchEmployees` return type updated to `ResponseEntity<ApiResponse<PagedResponse<EmployeeSummaryResponse>>>`; body uses `PagedResponse.from(employees)`; removed `HashMap` import
- `controller/MasterDataController.java` — All 9 paginated endpoints updated: return types changed from `Map<String, Object>` → `PagedResponse<XxxResponse>`; bodies use `PagedResponse.from(page)`; removed `HashMap`/`Map` imports

*`PagedResponse.java` already existed with a `from(Page<T>)` factory — no new file created.*

---

## Task 16 — Fix Inconsistent Service Pattern (Medium)

**Decision:** Removed the `impl/` sub-package hybrid. Concrete service classes promoted to their parent package.

**Files changed:**

| Action | File |
|--------|------|
| **Replaced** interface with concrete `@Service` class | `service/PromotionService.java` |
| **Deleted** | `service/impl/PromotionServiceImpl.java` |
| **Replaced** interface with concrete `@Service` class | `service/salary/SalaryCalculationService.java` |
| **Deleted** | `service/impl/SalaryCalculationServiceImpl.java` |

Controllers required no changes — import paths already pointed to the correct packages.

---

## Task 17 — Fix SecurityConfig Issues (Low)

**File:** `config/SecurityConfig.java`

**Changes:**
- Removed `securedEnabled = true` from `@EnableMethodSecurity` (only `prePostEnabled = true` retained)
- Added inline comment: `// CSRF disabled: stateless JWT API — no session cookies are used`

---

# Earlier Backend Audit Fixes

## Fix #10 — Inline Fully Qualified Class Names (FQCNs)
**Replaced** inline fully-qualified class names (e.g., `com.jeevantech.payroll.entity.Employee`) with imported types.

---

## Fix #11 — Missing Annotations
**Added** missing Spring annotations where required:
- `@Service`, `@Repository`, `@RestController`, `@RequestMapping`
- Swagger `@Tag`, `@Operation`, `@SecurityRequirement`

---

## Fix #12 — Wrong Authorities
**Corrected** `@PreAuthorize` authority expressions to match the `ENTITY:OPERATION` RBAC permission format.

---

## Fix #13 — Misplaced Config Classes
**Moved** configuration classes to the `config` package where they belong.

---

## Fix #14 — `SecurityConfig`
**Fixed** Spring Security configuration:
- Correct filter chain ordering
- Proper CSRF/session state configuration for stateless JWT usage
- Updated authorization rules

---

## Fix #15 — `GlobalExceptionHandler`
**Improved** the global exception handler:
- Consistent error response structure
- Proper HTTP status mapping
- Added handlers for consolidated custom exceptions

---

## Fix #16 — Filter Order
**Corrected** the execution order of Spring Security filters and custom filters to match Spring Boot 3 / Spring Security 6 expectations.

---

## Fix #17 — Consolidate `DuplicateEmployeeException`
**Merged** scattered duplicate-employee exception classes into a single `DuplicateResourceException` used consistently across the codebase.

---

## Fix #20 — Split `UserManagementController` + `UserManagementService`
**Before**
- `UserManagementController.java` — 838 lines, 7 domain sections
- `UserManagementService.java` — 847 lines, same 7 domain sections

**After**
Created 4 focused controllers and 4 focused services:

| Domain | Controller | Service |
|---|---|---|
| Users (original scope) | `UserManagementController` (121 lines) | `UserManagementService` (222 lines) |
| Roles & role-permissions | `RoleController` (210 lines) | `RoleService` (256 lines) |
| Auth permissions | `AuthPermissionController` (77 lines) | `AuthPermissionService` (86 lines) |
| Entities / Operations / Entity-Operations | `EntityController` (267 lines) | `EntityService` (253 lines) |
| Access roles | `AccessRoleController` (219 lines) | `AccessRoleService` (109 lines) |

**Key notes:**
- `UserManagementController` now contains only user-management endpoints (`/users/*`, `/my-profile`, etc.).
- `UserManagementService` now contains only user-related methods.
- Replaced `System.out.println` with `log.debug` in `getUserPermissions`.
- Avoided naming collision with existing TAMS `PermissionController` / `PermissionService` (leave/on-duty) by using `AuthPermissionController` / `AuthPermissionService`.
- `PromotionController.java` was also recreated to remove duplicate class definitions left by a previous write corruption.

---

## Files Created

- `RoleController.java`
- `RoleService.java`
- `AuthPermissionController.java`
- `AuthPermissionService.java`
- `EntityController.java`
- `EntityService.java`
- `AccessRoleController.java`
- `AccessRoleService.java`

---

## Verification

- **Backend compile:** `mvn clean compile` succeeds (only pre-existing TAMS `AttendanceService` errors remain unrelated to these fixes).
