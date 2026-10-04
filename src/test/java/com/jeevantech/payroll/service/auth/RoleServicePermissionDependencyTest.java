package com.jeevantech.payroll.service.auth;

import com.jeevantech.payroll.dto.request.auth.UpdateRolePermissionRequest;
import com.jeevantech.payroll.entity.auth.AuthEntity;
import com.jeevantech.payroll.entity.auth.AuthEntityOperation;
import com.jeevantech.payroll.entity.auth.AuthOperation;
import com.jeevantech.payroll.entity.auth.AuthRole;
import com.jeevantech.payroll.entity.auth.AuthRoleEntityOperation;
import com.jeevantech.payroll.repository.auth.AuthPermissionRepository;
import com.jeevantech.payroll.repository.auth.AuthRoleEntityOperationRepository;
import com.jeevantech.payroll.repository.auth.AuthRoleRepository;
import com.jeevantech.payroll.repository.auth.EntityOperationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A page opens only with its view, so the matrix save keeps actions and views together:
 * granting an action also grants the entity's view, and revoking the last view drops the actions.
 */
@DisplayName("Role matrix - an action never exists without its view")
class RoleServicePermissionDependencyTest {

    private final List<AuthEntityOperation> catalogue = new ArrayList<>();
    private final List<AuthRoleEntityOperation> held = new ArrayList<>();
    private AuthRole role;
    private RoleService service;
    private int nextId = 1;

    @BeforeEach
    void setUp() {
        role = new AuthRole();
        role.setRoleId(7);
        role.setRoleCode("HRM");

        AuthRoleRepository roles = mock(AuthRoleRepository.class);
        when(roles.findById(7)).thenReturn(Optional.of(role));
        EntityOperationRepository entityOperations = mock(EntityOperationRepository.class);
        when(entityOperations.findAll()).thenAnswer(i -> new ArrayList<>(catalogue));
        when(entityOperations.findById(anyInt())).thenAnswer(i ->
                catalogue.stream().filter(eo -> eo.getEntityOperationId().equals(i.getArgument(0))).findFirst());

        AuthRoleEntityOperationRepository mappings = mock(AuthRoleEntityOperationRepository.class);
        when(mappings.findByRole_RoleId(7)).thenAnswer(i -> new ArrayList<>(held));
        when(mappings.existsByRole_RoleIdAndEntityOperation_EntityOperationId(anyInt(), anyInt())).thenAnswer(i ->
                held.stream().anyMatch(m -> m.getEntityOperation().getEntityOperationId().equals(i.getArgument(1))));
        when(mappings.findByRole_RoleIdAndEntityOperation_EntityOperationId(anyInt(), anyInt())).thenAnswer(i ->
                held.stream().filter(m -> m.getEntityOperation().getEntityOperationId().equals(i.getArgument(1)))
                        .findFirst());
        when(mappings.save(any(AuthRoleEntityOperation.class))).thenAnswer(i -> {
            held.add(i.getArgument(0));
            return i.getArgument(0);
        });
        doAnswer(i -> {
            held.remove((AuthRoleEntityOperation) i.getArgument(0));
            return null;
        }).when(mappings).delete(any(AuthRoleEntityOperation.class));

        service = new RoleService(mock(com.jeevantech.payroll.security.CachedUserPrincipalLoader.class), roles, mock(AuthPermissionRepository.class), entityOperations, mappings);

        for (String op : List.of("VIEW_ALL", "VIEW_OWN", "CREATE", "UPDATE", "APPLY")) {
            add("LOAN", op);
        }
        for (String op : List.of("VIEW_ALL", "VIEW_OWN", "APPLY", "APPROVE")) {
            add("LEAVE", op);
        }
        for (String op : List.of("VIEW_ALL", "VIEW_OWN", "VIEW_DIVISIONWISE", "VIEW_DETAIL", "UPDATE", "APPROVE")) {
            add("EMPLOYEE", op);
        }
        for (String op : List.of("VIEW", "CREATE", "APPROVE")) {
            add("MANUAL_PUNCH", op);
        }
        for (String op : List.of("CREATE")) {
            add("NO_VIEW_ENTITY", op);
        }
    }

    private AuthEntityOperation add(String entity, String operation) {
        AuthEntityOperation eo = AuthEntityOperation.builder()
                .entityOperationId(nextId++)
                .entity(AuthEntity.builder().entityCode(entity).build())
                .operation(AuthOperation.builder().operationName(operation).build())
                .isActive(true)
                .build();
        catalogue.add(eo);
        return eo;
    }

    private AuthEntityOperation pair(String entity, String operation) {
        return catalogue.stream()
                .filter(eo -> eo.getEntity().getEntityCode().equals(entity)
                        && eo.getOperation().getOperationName().equals(operation))
                .findFirst().orElseThrow();
    }

    private void hold(String entity, String operation) {
        held.add(AuthRoleEntityOperation.builder().role(role).entityOperation(pair(entity, operation)).build());
    }

    private void toggle(String entity, String operation, int value) {
        UpdateRolePermissionRequest request = new UpdateRolePermissionRequest();
        request.setRoleId(7);
        request.setEntityOperationId(pair(entity, operation).getEntityOperationId());
        request.setValue(value);
        service.updateRolePermission(request);
    }

    private Set<String> granted() {
        return held.stream()
                .map(m -> m.getEntityOperation().getEntity().getEntityCode() + ":"
                        + m.getEntityOperation().getOperation().getOperationName())
                .collect(Collectors.toCollection(TreeSet::new));
    }

    @Test
    @DisplayName("granting a management action also grants VIEW_ALL")
    void managementActionGrantsViewAll() {
        toggle("LOAN", "CREATE", 1);
        assertThat(granted()).containsExactly("LOAN:CREATE", "LOAN:VIEW_ALL");
    }

    @Test
    @DisplayName("granting a self-service action grants only VIEW_OWN, never the wider view")
    void selfServiceActionGrantsViewOwn() {
        toggle("LEAVE", "APPLY", 1);
        assertThat(granted()).containsExactly("LEAVE:APPLY", "LEAVE:VIEW_OWN");
    }

    @Test
    @DisplayName("an existing view is kept and nothing extra is granted")
    void existingViewIsReused() {
        hold("LOAN", "VIEW_OWN");
        toggle("LOAN", "UPDATE", 1);
        assertThat(granted()).containsExactly("LOAN:UPDATE", "LOAN:VIEW_OWN");
    }

    @Test
    @DisplayName("an approval inbox opens with the employee view, not the entity's own view")
    void inboxApprovalGrantsEmployeeView() {
        toggle("LEAVE", "APPROVE", 1);
        assertThat(granted()).containsExactly("EMPLOYEE:VIEW_OWN", "LEAVE:APPROVE");
    }

    @Test
    @DisplayName("an approver who already has any employee view gets nothing extra")
    void inboxApprovalKeepsExistingEmployeeView() {
        hold("EMPLOYEE", "VIEW_DIVISIONWISE");
        toggle("LEAVE", "APPROVE", 1);
        assertThat(granted()).containsExactly("EMPLOYEE:VIEW_DIVISIONWISE", "LEAVE:APPROVE");
    }

    @Test
    @DisplayName("an entity with no view operation just gets the action")
    void entityWithoutViewIsLeftAlone() {
        toggle("NO_VIEW_ENTITY", "CREATE", 1);
        assertThat(granted()).containsExactly("NO_VIEW_ENTITY:CREATE");
    }

    @Test
    @DisplayName("granting a view operation grants nothing else")
    void grantingAViewAddsNothing() {
        toggle("LOAN", "VIEW_ALL", 1);
        assertThat(granted()).containsExactly("LOAN:VIEW_ALL");
    }

    @Test
    @DisplayName("account controls on the employee page do not imply a view")
    void detailOperationsDoNotImplyView() {
        toggle("EMPLOYEE", "VIEW_DETAIL", 1);
        assertThat(granted()).containsExactly("EMPLOYEE:VIEW_DETAIL");
    }

    @Test
    @DisplayName("revoking the last view drops the entity's actions")
    void revokingLastViewDropsActions() {
        hold("LOAN", "VIEW_ALL");
        hold("LOAN", "CREATE");
        hold("LOAN", "UPDATE");
        hold("LEAVE", "VIEW_OWN");
        toggle("LOAN", "VIEW_ALL", 0);
        assertThat(granted()).containsExactly("LEAVE:VIEW_OWN");
    }

    @Test
    @DisplayName("revoking one view keeps the actions while another view remains")
    void revokingOneOfTwoViewsKeepsActions() {
        hold("LOAN", "VIEW_ALL");
        hold("LOAN", "VIEW_OWN");
        hold("LOAN", "CREATE");
        toggle("LOAN", "VIEW_ALL", 0);
        assertThat(granted()).containsExactly("LOAN:CREATE", "LOAN:VIEW_OWN");
    }

    @Test
    @DisplayName("revoking a view leaves an approver's inbox permission alone")
    void revokingViewKeepsInboxApproval() {
        hold("EMPLOYEE", "VIEW_OWN");
        hold("EMPLOYEE", "APPROVE");
        toggle("EMPLOYEE", "VIEW_OWN", 0);
        assertThat(granted()).containsExactly("EMPLOYEE:APPROVE");
    }

    @Test
    @DisplayName("revoking an action leaves the view in place")
    void revokingActionKeepsView() {
        hold("LOAN", "VIEW_ALL");
        hold("LOAN", "CREATE");
        toggle("LOAN", "CREATE", 0);
        assertThat(granted()).containsExactly("LOAN:VIEW_ALL");
    }
}
