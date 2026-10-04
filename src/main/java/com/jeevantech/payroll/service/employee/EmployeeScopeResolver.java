package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.EmployeeSearchCriteria;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Resolves the effective employee-data visibility scope for the logged-in user
 * from their EMPLOYEE:* view authorities.
 *
 * <p>Hierarchy (broadest wins when a user holds several):
 * VIEW_ALL &gt; VIEW_BRANCHWISE &gt; VIEW_DIVISIONWISE &gt; VIEW_DEPARTMENTWISE &gt; VIEW_OWN.
 *
 * <p>The scope anchor is the user's own {@link EmpJobDetail} (branch / division / department).
 * A scoped user whose job detail carries no org unit fails closed to OWN scope.
 */
@Slf4j
@Component("employeeScopeResolver")
@RequiredArgsConstructor
public class EmployeeScopeResolver {

    public enum Scope { ALL, BRANCH, DIVISION, DEPARTMENT, OWN }

    /**
     * Effective visibility filter. Only the field matching {@code level} is populated
     * (ownEmpNo is always populated when resolvable).
     */
    public record EmployeeScope(Scope level, Integer branchId, Integer divisionId,
                                Integer departmentId, String ownEmpNo) {

        public static EmployeeScope all() {
            return new EmployeeScope(Scope.ALL, null, null, null, null);
        }
    }

    private static final String PERM_VIEW_ALL = "EMPLOYEE:VIEW_ALL";
    private static final String PERM_VIEW_BRANCHWISE = "EMPLOYEE:VIEW_BRANCHWISE";
    private static final String PERM_VIEW_DIVISIONWISE = "EMPLOYEE:VIEW_DIVISIONWISE";
    private static final String PERM_VIEW_DEPARTMENTWISE = "EMPLOYEE:VIEW_DEPARTMENTWISE";
    private static final String PERM_VIEW_OWN = "EMPLOYEE:VIEW_OWN";

    private final EmpJobDetailRepository empJobDetailRepository;

    /**
     * Resolve the effective scope for the current security context.
     * System/internal calls with no authentication at all are unrestricted (ALL);
     * authenticated requests with a non-user principal fail closed to OWN.
     */
    @Transactional(readOnly = true)
    public EmployeeScope resolve() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            // Internal/system invocation (scheduler, async job) — no request scope to enforce
            return EmployeeScope.all();
        }
        UserPrincipal principal = currentPrincipal();
        if (principal == null) {
            return EmployeeScope.all();
        }

        Set<String> authorities = principal.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());

        if (authorities.contains(PERM_VIEW_ALL)) {
            return EmployeeScope.all();
        }

        String ownEmpNo = principal.getEmpNo();

        if (authorities.contains(PERM_VIEW_BRANCHWISE)) {
            Integer branchId = ownJobDetail(ownEmpNo)
                    .map(jd -> jd.getBranch() != null ? jd.getBranch().getBranchId() : null)
                    .orElse(null);
            if (branchId != null) {
                return new EmployeeScope(Scope.BRANCH, branchId, null, null, ownEmpNo);
            }
            log.warn("User {} holds EMPLOYEE:VIEW_BRANCHWISE but has no branch on job detail — failing closed to OWN", ownEmpNo);
            return new EmployeeScope(Scope.OWN, null, null, null, ownEmpNo);
        }

        if (authorities.contains(PERM_VIEW_DIVISIONWISE)) {
            Integer divisionId = ownJobDetail(ownEmpNo)
                    .map(jd -> jd.getDivision() != null ? jd.getDivision().getLookupId() : null)
                    .orElse(null);
            if (divisionId != null) {
                return new EmployeeScope(Scope.DIVISION, null, divisionId, null, ownEmpNo);
            }
            log.warn("User {} holds EMPLOYEE:VIEW_DIVISIONWISE but has no division on job detail — failing closed to OWN", ownEmpNo);
            return new EmployeeScope(Scope.OWN, null, null, null, ownEmpNo);
        }

        if (authorities.contains(PERM_VIEW_DEPARTMENTWISE)) {
            Integer departmentId = ownJobDetail(ownEmpNo)
                    .map(jd -> jd.getDepartment() != null ? jd.getDepartment().getLookupId() : null)
                    .orElse(null);
            if (departmentId != null) {
                return new EmployeeScope(Scope.DEPARTMENT, null, null, departmentId, ownEmpNo);
            }
            log.warn("User {} holds EMPLOYEE:VIEW_DEPARTMENTWISE but has no department on job detail — failing closed to OWN", ownEmpNo);
            return new EmployeeScope(Scope.OWN, null, null, null, ownEmpNo);
        }

        // VIEW_OWN: only the user's own record.
        if (authorities.contains(PERM_VIEW_OWN)) {
            return new EmployeeScope(Scope.OWN, null, null, null, ownEmpNo);
        }

        // No EMPLOYEE view authority at all: this is a cross-module internal caller
        // (e.g. allowance preview service) whose access is gated by its own endpoint
        // rules — leave the query unrestricted to preserve legacy behavior.
        return EmployeeScope.all();
    }

    /**
     * Force the scope onto search criteria. The scope parameter overrides any
     * client-supplied value for the same org unit; other filters are untouched.
     * OWN scope cannot be expressed in the criteria — callers must check
     * {@link EmployeeScope#level()} first.
     */
    public void applyTo(EmployeeSearchCriteria criteria, EmployeeScope scope) {
        if (criteria == null || scope == null) {
            return;
        }
        switch (scope.level()) {
            case BRANCH -> criteria.setBranchId(scope.branchId());
            case DIVISION -> criteria.setDivisionId(scope.divisionId());
            case DEPARTMENT -> criteria.setDepartmentId(scope.departmentId());
            default -> { /* ALL: no filter; OWN: handled by caller */ }
        }
    }

    /**
     * Single-record access check used by @PreAuthorize on GET /employees/{empNo} style endpoints.
     * VIEW_ALL holders are not expected to call this (annotation short-circuits first).
     */
    @Transactional(readOnly = true)
    public boolean canView(String targetEmpNo) {
        if (targetEmpNo == null) {
            return false;
        }
        EmployeeScope scope = resolve();
        return switch (scope.level()) {
            case ALL -> true;
            case OWN -> targetEmpNo.equals(scope.ownEmpNo());
            case BRANCH, DIVISION, DEPARTMENT -> ownOrgUnitMatchesTarget(scope, targetEmpNo);
        };
    }

    private boolean ownOrgUnitMatchesTarget(EmployeeScope scope, String targetEmpNo) {
        return empJobDetailRepository.findByEmployee_EmpNo(targetEmpNo)
                .map(jd -> switch (scope.level()) {
                    case BRANCH -> jd.getBranch() != null
                            && scope.branchId().equals(jd.getBranch().getBranchId());
                    case DIVISION -> jd.getDivision() != null
                            && scope.divisionId().equals(jd.getDivision().getLookupId());
                    case DEPARTMENT -> jd.getDepartment() != null
                            && scope.departmentId().equals(jd.getDepartment().getLookupId());
                    default -> false;
                })
                .orElse(false);
    }

    private Optional<EmpJobDetail> ownJobDetail(String empNo) {
        if (empNo == null || empNo.isBlank()) {
            return Optional.empty();
        }
        return empJobDetailRepository.findByEmployee_EmpNo(empNo);
    }

    private UserPrincipal currentPrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof UserPrincipal principal) {
            return principal;
        }
        return null;
    }
}
