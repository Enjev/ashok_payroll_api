package com.jeevantech.payroll.service.auth;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Dependency rules for the role-permission matrix.
 *
 * <p>A page opens only with its VIEW permission, so an action operation (create, update, approve...)
 * is meaningless without a view on the same entity. The matrix save uses these rules to grant the
 * matching view together with the action and to drop the actions when the last view is revoked.
 */
final class PermissionRules {

    private PermissionRules() {
    }

    /** Operations that let a role open the entity's pages. */
    static final Set<String> VIEW_OPS = Set.of(
            "VIEW", "VIEW_ALL", "VIEW_OWN", "VIEW_TEAM",
            "VIEW_BRANCHWISE", "VIEW_DIVISIONWISE", "VIEW_DEPARTMENTWISE");

    /** Employee-scoped views. Approval inboxes open with any of these. */
    static final Set<String> EMPLOYEE_VIEW_OPS = Set.of(
            "VIEW_ALL", "VIEW_BRANCHWISE", "VIEW_DIVISIONWISE", "VIEW_DEPARTMENTWISE", "VIEW_OWN");

    /** Self-service operations: the implied view is the narrow one (VIEW_OWN). */
    static final Set<String> SELF_OPS = Set.of("APPLY", "WITHDRAW", "UPDATE_OWN", "UPLOAD", "EXPORT");

    /** Entities whose APPROVE opens an inbox that is keyed on the employee view instead of the entity view. */
    static final Set<String> INBOX_ENTITIES = Set.of(
            "LEAVE", "OVERTIME", "ON_DUTY", "EXIT_PROCESS", "MANUAL_PUNCH", "EMPLOYEE");

    /** Operations that never imply a view (they are themselves views or account controls). */
    private static final Set<String> NO_VIEW_REQUIRED = Set.of(
            "VIEW_DETAIL", "PASSWORD_UPDATE", "LOGIN_ACCESS", "TWO_FA_UPDATE");

    static boolean isViewOp(String operation) {
        return operation != null && VIEW_OPS.contains(operation);
    }

    static boolean requiresView(String operation) {
        return operation != null && !VIEW_OPS.contains(operation) && !NO_VIEW_REQUIRED.contains(operation);
    }

    static boolean isInboxApproval(String entityCode, String operation) {
        return "APPROVE".equals(operation) && INBOX_ENTITIES.contains(entityCode);
    }

    /** View operations to try, in order, for the operation being granted. */
    static List<String> viewPreference(String operation) {
        return SELF_OPS.contains(operation)
                ? List.of("VIEW_OWN", "VIEW", "VIEW_ALL")
                : List.of("VIEW_ALL", "VIEW", "VIEW_OWN");
    }

    /**
     * The view grant ({@code ENTITY:OPERATION}) that granting {@code entityCode:operation} needs on top of
     * {@code held}, or empty when the role already has it, the operation needs none, or the catalogue has
     * no view to give. Approval inboxes are keyed on the employee view instead of the entity's own.
     *
     * @param held      the role's grants as {@code ENTITY:OPERATION}
     * @param catalogue every active {@code ENTITY:OPERATION} that exists in this environment
     */
    static Optional<String> requiredViewFor(String entityCode, String operation, Set<String> held,
            Set<String> catalogue) {
        if (!requiresView(operation)) {
            return Optional.empty();
        }
        if (isInboxApproval(entityCode, operation)) {
            boolean hasEmployeeView = EMPLOYEE_VIEW_OPS.stream().anyMatch(v -> held.contains("EMPLOYEE:" + v));
            return hasEmployeeView || !catalogue.contains("EMPLOYEE:VIEW_OWN")
                    ? Optional.empty()
                    : Optional.of("EMPLOYEE:VIEW_OWN");
        }
        if (VIEW_OPS.stream().anyMatch(v -> held.contains(entityCode + ":" + v))) {
            return Optional.empty();
        }
        return viewPreference(operation).stream()
                .map(viewOp -> entityCode + ":" + viewOp)
                .filter(catalogue::contains)
                .findFirst();
    }

    /** Every view a whole grant set is missing, so the set can be made consistent in one pass. */
    static Set<String> requiredViews(Set<String> grants, Set<String> catalogue) {
        Set<String> missing = new TreeSet<>();
        for (String grant : new TreeSet<>(grants)) {
            int split = grant.indexOf(':');
            if (split <= 0) {
                continue;
            }
            requiredViewFor(grant.substring(0, split), grant.substring(split + 1), grants, catalogue)
                    .ifPresent(missing::add);
        }
        return missing;
    }
}
