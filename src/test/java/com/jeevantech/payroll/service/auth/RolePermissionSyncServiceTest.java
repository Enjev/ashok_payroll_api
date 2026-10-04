package com.jeevantech.payroll.service.auth;

import com.jeevantech.payroll.dto.request.auth.RoleSyncBundle;
import com.jeevantech.payroll.dto.request.auth.RoleSyncBundle.RoleEntry;
import com.jeevantech.payroll.dto.response.auth.RoleSyncApplyResponse;
import com.jeevantech.payroll.dto.response.auth.RoleSyncPreviewResponse;
import com.jeevantech.payroll.dto.response.auth.RoleSyncPreviewResponse.RolePlan;
import com.jeevantech.payroll.entity.auth.AuthEntity;
import com.jeevantech.payroll.entity.auth.AuthEntityOperation;
import com.jeevantech.payroll.entity.auth.AuthOperation;
import com.jeevantech.payroll.entity.auth.AuthRole;
import com.jeevantech.payroll.entity.auth.AuthRoleEntityOperation;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.auth.AuthRoleEntityOperationRepository;
import com.jeevantech.payroll.repository.auth.AuthRoleRepository;
import com.jeevantech.payroll.repository.auth.EntityOperationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Role sync - export, preview and apply between environments")
class RolePermissionSyncServiceTest {

    private static final Set<String> ADMIN = Set.of("Admin");

    private final List<AuthEntityOperation> catalogue = new ArrayList<>();
    private final List<AuthRole> roles = new ArrayList<>();
    private final List<AuthRoleEntityOperation> held = new ArrayList<>();
    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-09-29T10:00:00Z"));
    private final AtomicReference<String> schemaVersion = new AtomicReference<>("2.123");
    private RolePermissionSyncService service;
    private int nextId = 1;

    @BeforeEach
    void setUp() {
        AuthRoleRepository roleRepository = mock(AuthRoleRepository.class);
        when(roleRepository.findAll()).thenAnswer(i -> new ArrayList<>(roles));
        when(roleRepository.findByRoleCode(anyString())).thenAnswer(i ->
                roles.stream().filter(r -> r.getRoleCode().equals(i.getArgument(0))).findFirst());
        when(roleRepository.save(any(AuthRole.class))).thenAnswer(i -> {
            AuthRole role = i.getArgument(0);
            if (role.getRoleId() == null) {
                role.setRoleId(nextId++);
                roles.add(role);
            }
            return role;
        });

        EntityOperationRepository entityOperations = mock(EntityOperationRepository.class);
        when(entityOperations.findAll()).thenAnswer(i -> new ArrayList<>(catalogue));

        AuthRoleEntityOperationRepository mappings = mock(AuthRoleEntityOperationRepository.class);
        when(mappings.findByRole_RoleId(anyInt())).thenAnswer(i ->
                held.stream().filter(m -> m.getRole().getRoleId().equals(i.getArgument(0)))
                        .collect(Collectors.toList()));
        when(mappings.save(any(AuthRoleEntityOperation.class))).thenAnswer(i -> {
            held.add(i.getArgument(0));
            return i.getArgument(0);
        });
        doAnswer(i -> {
            held.remove((AuthRoleEntityOperation) i.getArgument(0));
            return null;
        }).when(mappings).delete(any(AuthRoleEntityOperation.class));

        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(String.class))).thenAnswer(i -> schemaVersion.get());
        Environment environment = mock(Environment.class);
        when(environment.getActiveProfiles()).thenReturn(new String[] { "staging" });

        service = new RolePermissionSyncService(mock(com.jeevantech.payroll.security.CachedUserPrincipalLoader.class), roleRepository, entityOperations, mappings, jdbc, environment);
        service.setClock(new Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now.get();
            }
        });

        for (String grant : List.of(
                "WEBSITE_SETTINGS:VIEW_ALL", "WEBSITE_SETTINGS:CREATE",
                "EMPLOYEE:VIEW_ALL", "EMPLOYEE:VIEW_OWN", "EMPLOYEE:UPDATE", "EMPLOYEE:APPROVE",
                "LOAN:VIEW_ALL", "LOAN:VIEW_OWN", "LOAN:CREATE",
                "LEAVE:VIEW_OWN", "LEAVE:APPLY", "LEAVE:APPROVE")) {
            addCatalogue(grant);
        }
        addRole("Admin", "Administrator", "WEBSITE_SETTINGS:VIEW_ALL", "WEBSITE_SETTINGS:CREATE",
                "EMPLOYEE:VIEW_ALL", "LOAN:VIEW_ALL", "LOAN:CREATE");
        addRole("Staff", "Staff", "LEAVE:VIEW_OWN", "LEAVE:APPLY");
    }

    // ── fixtures ────────────────────────────────────────────────────────────

    private void addCatalogue(String grant) {
        String[] parts = grant.split(":");
        catalogue.add(AuthEntityOperation.builder()
                .entityOperationId(nextId++)
                .entity(AuthEntity.builder().entityCode(parts[0]).build())
                .operation(AuthOperation.builder().operationName(parts[1]).build())
                .isActive(true)
                .build());
    }

    private AuthRole addRole(String code, String displayName, String... grants) {
        AuthRole role = new AuthRole();
        role.setRoleId(nextId++);
        role.setRoleCode(code);
        role.setRoleDisplayName(displayName);
        role.setIsActive(true);
        roles.add(role);
        for (String grant : grants) {
            hold(role, grant);
        }
        return role;
    }

    private void hold(AuthRole role, String grant) {
        AuthEntityOperation pair = catalogue.stream()
                .filter(eo -> (eo.getEntity().getEntityCode() + ":" + eo.getOperation().getOperationName())
                        .equals(grant))
                .findFirst().orElseThrow();
        held.add(AuthRoleEntityOperation.builder().role(role).entityOperation(pair).build());
    }

    private Set<String> grantsOf(String roleCode) {
        return held.stream()
                .filter(m -> m.getRole().getRoleCode().equals(roleCode))
                .map(m -> m.getEntityOperation().getEntity().getEntityCode() + ":"
                        + m.getEntityOperation().getOperation().getOperationName())
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static RoleEntry entry(String code, String... grants) {
        return new RoleEntry(code, code, null, null, true, List.of(grants));
    }

    private RoleSyncBundle bundle(RoleEntry... entries) {
        List<RoleEntry> list = List.of(entries);
        return new RoleSyncBundle(RoleSyncBundle.FORMAT, 1, "2026-09-29T09:00:00Z", "someone",
                new RoleSyncBundle.Source("staging", "2.123"), RolePermissionSyncService.checksum(list), list);
    }

    private RolePlan plan(RoleSyncPreviewResponse preview, String code) {
        return preview.roles().stream().filter(r -> r.code().equals(code)).findFirst().orElseThrow();
    }

    private RoleSyncPreviewResponse previewOf(RoleSyncBundle bundle, RolePermissionSyncService.Mode mode) {
        return service.preview(bundle, mode, "admin@x", ADMIN);
    }

    // ── export ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("export lists every role with sorted, de-duplicated grants and where it came from")
    void exportListsRolesAndGrants() {
        hold(roles.get(1), "LEAVE:VIEW_OWN"); // duplicate row, as on the Supervisor role today
        RoleSyncBundle bundle = service.export(null, "admin@x");
        assertThat(bundle.format()).isEqualTo("payroll-role-permissions");
        assertThat(bundle.source().env()).isEqualTo("staging");
        assertThat(bundle.source().schemaVersion()).isEqualTo("2.123");
        assertThat(bundle.roles()).extracting(RoleEntry::code).containsExactly("Admin", "Staff");
        assertThat(bundle.roles().get(1).grants()).containsExactly("LEAVE:APPLY", "LEAVE:VIEW_OWN");
        assertThat(bundle.checksum()).isEqualTo(RolePermissionSyncService.checksum(bundle.roles()));
    }

    @Test
    @DisplayName("export can be limited to some roles, and an unknown role is refused")
    void exportFiltersRoles() {
        assertThat(service.export(List.of("Staff"), "a").roles()).extracting(RoleEntry::code)
                .containsExactly("Staff");
        assertThatThrownBy(() -> service.export(List.of("Nope"), "a")).isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("an exported file reads back and matches its checksum")
    void exportRoundTripsThroughJson() {
        RoleSyncBundle exported = service.export(null, "admin@x");
        RoleSyncBundle parsed = service.parse(service.toJson(exported));
        assertThat(parsed.roles()).isEqualTo(exported.roles());
        assertThat(RolePermissionSyncService.checksum(parsed.roles())).isEqualTo(exported.checksum());
    }

    // ── parse ───────────────────────────────────────────────────────────────

    private static byte[] json(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("parse rejects empty, oversize, non-JSON, wrong format and wrong version files")
    void parseRejectsBadFiles() {
        assertThatThrownBy(() -> service.parse(new byte[0])).hasMessageContaining("empty");
        assertThatThrownBy(() -> service.parse(new byte[RolePermissionSyncService.MAX_BYTES + 1]))
                .hasMessageContaining("larger");
        assertThatThrownBy(() -> service.parse(json("not json"))).hasMessageContaining("not a valid");
        assertThatThrownBy(() -> service.parse(json("{\"format\":\"other\",\"version\":1,\"roles\":[]}")))
                .hasMessageContaining("format");
        assertThatThrownBy(() -> service.parse(json(
                "{\"format\":\"payroll-role-permissions\",\"version\":9,\"roles\":[{\"code\":\"A\"}]}")))
                .hasMessageContaining("version");
        assertThatThrownBy(() -> service.parse(json(
                "{\"format\":\"payroll-role-permissions\",\"version\":1,\"roles\":[]}")))
                .hasMessageContaining("no roles");
    }

    @Test
    @DisplayName("parse rejects malformed grants, bad role codes and duplicate roles")
    void parseRejectsBadContent() {
        String head = "{\"format\":\"payroll-role-permissions\",\"version\":1,\"roles\":";
        assertThatThrownBy(() -> service.parse(json(head + "[{\"code\":\"A\",\"grants\":[\"lower:case\"]}]}")))
                .hasMessageContaining("Invalid grant");
        assertThatThrownBy(() -> service.parse(json(head + "[{\"code\":\"A;DROP\",\"grants\":[]}]}")))
                .hasMessageContaining("Invalid role code");
        assertThatThrownBy(() -> service.parse(json(head + "[{\"code\":\"A\"},{\"code\":\"A\"}]}")))
                .hasMessageContaining("twice");
    }

    // ── preview ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("merge adds missing grants and never removes")
    void mergeOnlyAdds() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("Staff", "LEAVE:VIEW_OWN", "EMPLOYEE:VIEW_OWN")),
                RolePermissionSyncService.Mode.MERGE);
        RolePlan staff = plan(preview, "Staff");
        assertThat(staff.status()).isEqualTo("UPDATE");
        assertThat(staff.added()).containsExactly("EMPLOYEE:VIEW_OWN");
        assertThat(staff.removed()).isEmpty();
        assertThat(grantsOf("Staff")).containsExactly("LEAVE:APPLY", "LEAVE:VIEW_OWN"); // preview writes nothing
    }

    @Test
    @DisplayName("replace makes the role match the file: adds and removes")
    void replaceAddsAndRemoves() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("Staff", "LEAVE:VIEW_OWN", "EMPLOYEE:VIEW_OWN")),
                RolePermissionSyncService.Mode.REPLACE);
        RolePlan staff = plan(preview, "Staff");
        assertThat(staff.added()).containsExactly("EMPLOYEE:VIEW_OWN");
        assertThat(staff.removed()).containsExactly("LEAVE:APPLY");
        assertThat(preview.summary().grantsAdded()).isEqualTo(1);
        assertThat(preview.summary().grantsRemoved()).isEqualTo(1);
    }

    @Test
    @DisplayName("a role that already matches is reported unchanged")
    void unchangedRole() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("Staff", "LEAVE:VIEW_OWN", "LEAVE:APPLY")), RolePermissionSyncService.Mode.REPLACE);
        assertThat(plan(preview, "Staff").status()).isEqualTo("UNCHANGED");
        assertThat(preview.summary().rolesUnchanged()).isEqualTo(1);
    }

    @Test
    @DisplayName("grants missing from this environment's catalogue are skipped and reported")
    void unknownGrantsAreSkipped() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("Staff", "LEAVE:VIEW_OWN", "LEAVE:APPLY", "FUTURE_MODULE:VIEW_ALL")),
                RolePermissionSyncService.Mode.MERGE);
        RolePlan staff = plan(preview, "Staff");
        assertThat(staff.unknownGrants()).containsExactly("FUTURE_MODULE:VIEW_ALL");
        assertThat(staff.added()).isEmpty();
        assertThat(staff.warnings()).anyMatch(w -> w.contains("do not exist"));
    }

    @Test
    @DisplayName("an action in the file gets its view added, so no imported role holds an action without one")
    void viewsAreAddedForActions() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("Staff", "LOAN:CREATE")), RolePermissionSyncService.Mode.MERGE);
        RolePlan staff = plan(preview, "Staff");
        assertThat(staff.added()).containsExactly("LOAN:CREATE", "LOAN:VIEW_ALL");
        assertThat(staff.autoAddedViews()).containsExactly("LOAN:VIEW_ALL");
    }

    @Test
    @DisplayName("an approver in the file gets the employee view, not the entity's own")
    void approverGetsEmployeeView() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("Staff", "LEAVE:APPROVE")), RolePermissionSyncService.Mode.MERGE);
        assertThat(plan(preview, "Staff").added()).containsExactly("EMPLOYEE:VIEW_OWN", "LEAVE:APPROVE");
    }

    @Test
    @DisplayName("replace also brings role metadata in line with the file; merge leaves it")
    void metadataFollowsReplaceOnly() {
        RoleEntry renamed = new RoleEntry("Staff", "Staff Members", "d", "T", true,
                List.of("LEAVE:VIEW_OWN", "LEAVE:APPLY"));
        assertThat(plan(previewOf(bundle(renamed), RolePermissionSyncService.Mode.REPLACE), "Staff")
                .metadataChanges()).containsExactlyInAnyOrder("display name", "description", "type");
        assertThat(plan(previewOf(bundle(renamed), RolePermissionSyncService.Mode.MERGE), "Staff").status())
                .isEqualTo("UNCHANGED");
    }

    @Test
    @DisplayName("a role that does not exist here is planned as a new role")
    void newRoleIsPlannedForCreation() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("Supervisor", "EMPLOYEE:VIEW_OWN")), RolePermissionSyncService.Mode.MERGE);
        assertThat(plan(preview, "Supervisor").status()).isEqualTo("CREATE");
        assertThat(preview.summary().rolesToCreate()).isEqualTo(1);
    }

    @Test
    @DisplayName("a role differing only by case from an existing one is skipped, never duplicated")
    void caseCollisionIsSkipped() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("STAFF", "LEAVE:VIEW_OWN")), RolePermissionSyncService.Mode.REPLACE);
        RolePlan role = plan(preview, "STAFF");
        assertThat(role.status()).isEqualTo("SKIPPED");
        assertThat(role.warnings()).anyMatch(w -> w.contains("differs only by case"));
    }

    @Test
    @DisplayName("an import that would strip the caller's own role management is blocked and gets no token")
    void lockOutIsBlocked() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("Admin", "EMPLOYEE:VIEW_ALL")), RolePermissionSyncService.Mode.REPLACE);
        assertThat(preview.blocked()).isTrue();
        assertThat(preview.token()).isNull();
        assertThat(preview.errors()).anyMatch(e -> e.contains("your own access"));
    }

    @Test
    @DisplayName("merge cannot lock the caller out")
    void mergeDoesNotLockOut() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("Admin", "EMPLOYEE:VIEW_ALL")), RolePermissionSyncService.Mode.MERGE);
        assertThat(preview.blocked()).isFalse();
        assertThat(preview.token()).isNotNull();
    }

    @Test
    @DisplayName("warns when the file is newer than this environment's schema, and when it was edited")
    void fileWarnings() {
        schemaVersion.set("2.120");
        RoleSyncBundle edited = new RoleSyncBundle(RoleSyncBundle.FORMAT, 1, null, null,
                new RoleSyncBundle.Source("staging", "2.123"), "0000", List.of(entry("Staff", "LEAVE:VIEW_OWN")));
        RoleSyncPreviewResponse preview = previewOf(edited, RolePermissionSyncService.Mode.MERGE);
        assertThat(preview.targetSchemaVersion()).isEqualTo("2.120");
        assertThat(preview.warnings()).anyMatch(w -> w.contains("schema version 2.123"));
        assertThat(preview.warnings()).anyMatch(w -> w.contains("checksum"));
    }

    @Test
    @DisplayName("versions compare numerically, not as text")
    void versionComparison() {
        assertThat(RolePermissionSyncService.compareVersions("2.123", "2.99")).isPositive();
        assertThat(RolePermissionSyncService.compareVersions("2.100", "2.100")).isZero();
        assertThat(RolePermissionSyncService.compareVersions("2.9", "2.10")).isNegative();
    }

    // ── apply ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("apply writes the previewed merge")
    void applyMerge() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("Staff", "LEAVE:VIEW_OWN", "EMPLOYEE:VIEW_OWN")), RolePermissionSyncService.Mode.MERGE);
        RoleSyncApplyResponse result = service.apply(preview.token(), "admin@x");
        assertThat(result.rolesUpdated()).isEqualTo(1);
        assertThat(result.grantsAdded()).isEqualTo(1);
        assertThat(grantsOf("Staff")).containsExactly("EMPLOYEE:VIEW_OWN", "LEAVE:APPLY", "LEAVE:VIEW_OWN");
    }

    @Test
    @DisplayName("apply writes the previewed replace, removals included")
    void applyReplace() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("Staff", "LEAVE:VIEW_OWN", "EMPLOYEE:VIEW_OWN")), RolePermissionSyncService.Mode.REPLACE);
        RoleSyncApplyResponse result = service.apply(preview.token(), "admin@x");
        assertThat(result.grantsRemoved()).isEqualTo(1);
        assertThat(grantsOf("Staff")).containsExactly("EMPLOYEE:VIEW_OWN", "LEAVE:VIEW_OWN");
    }

    @Test
    @DisplayName("apply creates a missing role with its metadata and grants, and leaves other roles alone")
    void applyCreatesRole() {
        Set<String> adminBefore = grantsOf("Admin");
        RoleEntry supervisor = new RoleEntry("Supervisor", "Supervisor", "Floor lead", "OPERATIONAL", true,
                List.of("EMPLOYEE:VIEW_OWN", "LOAN:CREATE"));
        RoleSyncPreviewResponse preview = previewOf(bundle(supervisor), RolePermissionSyncService.Mode.MERGE);
        RoleSyncApplyResponse result = service.apply(preview.token(), "admin@x");
        assertThat(result.rolesCreated()).isEqualTo(1);
        AuthRole created = roles.stream().filter(r -> r.getRoleCode().equals("Supervisor")).findFirst().orElseThrow();
        assertThat(created.getRoleDisplayName()).isEqualTo("Supervisor");
        assertThat(created.getRoleDescription()).isEqualTo("Floor lead");
        assertThat(created.getRoleType()).isEqualTo("OPERATIONAL");
        assertThat(grantsOf("Supervisor")).containsExactly("EMPLOYEE:VIEW_OWN", "LOAN:CREATE", "LOAN:VIEW_ALL");
        assertThat(grantsOf("Admin")).isEqualTo(adminBefore);
    }

    @Test
    @DisplayName("apply reports skipped roles and writes nothing for them")
    void applySkipsCollisions() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("STAFF", "EMPLOYEE:VIEW_OWN")), RolePermissionSyncService.Mode.MERGE);
        RoleSyncApplyResponse result = service.apply(preview.token(), "admin@x");
        assertThat(result.skippedRoles()).containsExactly("STAFF");
        assertThat(roles).hasSize(2);
    }

    @Test
    @DisplayName("a token works once")
    void tokenIsSingleUse() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("Staff", "EMPLOYEE:VIEW_OWN")), RolePermissionSyncService.Mode.MERGE);
        service.apply(preview.token(), "admin@x");
        assertThatThrownBy(() -> service.apply(preview.token(), "admin@x")).isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("a token expires after 15 minutes")
    void tokenExpires() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("Staff", "EMPLOYEE:VIEW_OWN")), RolePermissionSyncService.Mode.MERGE);
        now.set(now.get().plus(Duration.ofMinutes(16)));
        assertThatThrownBy(() -> service.apply(preview.token(), "admin@x")).hasMessageContaining("expired");
        assertThat(grantsOf("Staff")).doesNotContain("EMPLOYEE:VIEW_OWN");
    }

    @Test
    @DisplayName("a token cannot be used by someone else, or made up")
    void tokenIsBoundToTheUser() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("Staff", "EMPLOYEE:VIEW_OWN")), RolePermissionSyncService.Mode.MERGE);
        assertThatThrownBy(() -> service.apply(preview.token(), "someone-else@x"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.apply("made-up", "admin@x")).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.apply(null, "admin@x")).isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("apply plans again from live data, so a change made after the preview is not overwritten blindly")
    void applyUsesCurrentState() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("Staff", "LEAVE:VIEW_OWN", "LEAVE:APPLY", "EMPLOYEE:VIEW_OWN")),
                RolePermissionSyncService.Mode.MERGE);
        hold(roles.get(1), "EMPLOYEE:VIEW_OWN"); // someone grants it between preview and apply
        RoleSyncApplyResponse result = service.apply(preview.token(), "admin@x");
        assertThat(result.grantsAdded()).isZero();
        assertThat(grantsOf("Staff")).containsExactly("EMPLOYEE:VIEW_OWN", "LEAVE:APPLY", "LEAVE:VIEW_OWN");
    }

    @Test
    @DisplayName("an unchanged import applies as a no-op")
    void unchangedApplyIsNoOp() {
        RoleSyncPreviewResponse preview = previewOf(
                bundle(entry("Staff", "LEAVE:VIEW_OWN", "LEAVE:APPLY")), RolePermissionSyncService.Mode.REPLACE);
        RoleSyncApplyResponse result = service.apply(preview.token(), "admin@x");
        assertThat(result.rolesCreated() + result.rolesUpdated() + result.grantsAdded() + result.grantsRemoved())
                .isZero();
    }

    @Test
    @DisplayName("exporting then importing the same data changes nothing in either mode")
    void exportThenImportIsIdempotent() {
        RoleSyncBundle exported = service.parse(service.toJson(service.export(null, "admin@x")));
        for (RolePermissionSyncService.Mode mode : RolePermissionSyncService.Mode.values()) {
            RoleSyncPreviewResponse preview = previewOf(exported, mode);
            assertThat(preview.blocked()).isFalse();
            assertThat(preview.summary().grantsAdded() + preview.summary().grantsRemoved()
                    + preview.summary().rolesToCreate() + preview.summary().rolesToUpdate()).isZero();
        }
    }
}
