package com.jeevantech.payroll.service.auth;

import com.jeevantech.payroll.security.CachedUserPrincipalLoader;
import com.jeevantech.payroll.security.SupportProtection;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jeevantech.payroll.dto.request.auth.RoleSyncBundle;
import com.jeevantech.payroll.dto.response.auth.RoleSyncApplyResponse;
import com.jeevantech.payroll.dto.response.auth.RoleSyncPreviewResponse;
import com.jeevantech.payroll.dto.response.auth.RoleSyncPreviewResponse.RolePlan;
import com.jeevantech.payroll.dto.response.auth.RoleSyncPreviewResponse.Summary;
import com.jeevantech.payroll.entity.auth.AuthEntityOperation;
import com.jeevantech.payroll.entity.auth.AuthRole;
import com.jeevantech.payroll.entity.auth.AuthRoleEntityOperation;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.auth.AuthRoleEntityOperationRepository;
import com.jeevantech.payroll.repository.auth.AuthRoleRepository;
import com.jeevantech.payroll.repository.auth.EntityOperationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Moves roles and their grants between environments as a file.
 *
 * <p>Export writes every role with its {@code ENTITY:OPERATION} grants. Import is two steps: a preview
 * that computes the diff without writing, and an apply that redoes the plan against the live data and
 * writes it in one transaction. Only {@code auth_role} and {@code auth_role_entity_operation} are ever
 * touched: users, user-role assignments and the catalogue (which travels through Flyway) are not.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RolePermissionSyncService {

    /** MERGE only adds grants; REPLACE makes each role in the file match it exactly. */
    public enum Mode {
        MERGE, REPLACE
    }

    static final int MAX_BYTES = 2 * 1024 * 1024;
    static final int MAX_ROLES = 200;
    static final int MAX_GRANTS_PER_ROLE = 3000;
    private static final Duration TOKEN_TTL = Duration.ofMinutes(15);
    private static final Pattern GRANT = Pattern.compile("^[A-Z0-9_]{1,100}:[A-Z0-9_]{1,100}$");
    private static final Pattern ROLE_CODE = Pattern.compile("^[A-Za-z0-9_. \\-]{1,50}$");
    private static final String MANAGE_VIEW = "WEBSITE_SETTINGS:VIEW_ALL";
    private static final String MANAGE_WRITE = "WEBSITE_SETTINGS:CREATE";

    private final CachedUserPrincipalLoader principalLoader;
    private final AuthRoleRepository roleRepository;
    private final EntityOperationRepository entityOperationRepository;
    private final AuthRoleEntityOperationRepository roleEntityOperationRepository;
    private final JdbcTemplate jdbcTemplate;
    private final Environment environment;

    private Clock clock = Clock.systemUTC();
    private final ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .configure(SerializationFeature.INDENT_OUTPUT, true);
    private final Map<String, StoredPreview> previews = new ConcurrentHashMap<>();

    void setClock(Clock clock) {
        this.clock = clock;
    }

    // ── export ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public RoleSyncBundle export(Collection<String> roleCodes, String exportedBy) {
        Set<String> wanted = roleCodes == null ? Set.of() : new HashSet<>(roleCodes);
        List<AuthRole> roles = roleRepository.findAll().stream()
                .filter(SupportProtection::canSee)
                .sorted(Comparator.comparing(AuthRole::getRoleCode))
                .collect(Collectors.toList());
        Set<String> known = roles.stream().map(AuthRole::getRoleCode).collect(Collectors.toSet());
        for (String code : wanted) {
            if (!known.contains(code)) {
                throw new ValidationException("Unknown role: " + code);
            }
        }

        List<RoleSyncBundle.RoleEntry> entries = new ArrayList<>();
        for (AuthRole role : roles) {
            if (!wanted.isEmpty() && !wanted.contains(role.getRoleCode())) {
                continue;
            }
            entries.add(new RoleSyncBundle.RoleEntry(
                    role.getRoleCode(),
                    role.getRoleDisplayName(),
                    role.getRoleDescription(),
                    role.getRoleType(),
                    role.getIsActive(),
                    new ArrayList<>(grantsOf(role))));
        }
        return new RoleSyncBundle(
                RoleSyncBundle.FORMAT,
                RoleSyncBundle.CURRENT_VERSION,
                Instant.now(clock).toString(),
                exportedBy,
                new RoleSyncBundle.Source(environmentName(), targetSchemaVersion()),
                checksum(entries),
                entries);
    }

    public byte[] toJson(RoleSyncBundle bundle) {
        try {
            return mapper.writeValueAsBytes(bundle);
        } catch (Exception e) {
            throw new IllegalStateException("Could not write the role export", e);
        }
    }

    // ── parse ───────────────────────────────────────────────────────────────

    /** Reads and validates an uploaded file. Everything wrong with the file is reported as a 400. */
    public RoleSyncBundle parse(byte[] content) {
        if (content == null || content.length == 0) {
            throw new ValidationException("The file is empty");
        }
        if (content.length > MAX_BYTES) {
            throw new ValidationException("The file is larger than " + (MAX_BYTES / 1024 / 1024) + " MB");
        }
        RoleSyncBundle bundle;
        try {
            bundle = mapper.readValue(content, RoleSyncBundle.class);
        } catch (Exception e) {
            throw new ValidationException("The file is not a valid role-permission export", e);
        }
        if (bundle == null || !RoleSyncBundle.FORMAT.equals(bundle.format())) {
            throw new ValidationException("The file is not a role-permission export (format must be "
                    + RoleSyncBundle.FORMAT + ")");
        }
        if (!Objects.equals(bundle.version(), RoleSyncBundle.CURRENT_VERSION)) {
            throw new ValidationException("Unsupported export version " + bundle.version()
                    + "; this server reads version " + RoleSyncBundle.CURRENT_VERSION);
        }
        if (bundle.roles() == null || bundle.roles().isEmpty()) {
            throw new ValidationException("The file contains no roles");
        }
        if (bundle.roles().size() > MAX_ROLES) {
            throw new ValidationException("The file contains more than " + MAX_ROLES + " roles");
        }
        Set<String> seen = new HashSet<>();
        for (RoleSyncBundle.RoleEntry role : bundle.roles()) {
            if (role == null || role.code() == null || !ROLE_CODE.matcher(role.code()).matches()) {
                throw new ValidationException("Invalid role code: " + (role == null ? null : role.code()));
            }
            if (!seen.add(role.code())) {
                throw new ValidationException("Role appears twice in the file: " + role.code());
            }
            List<String> grants = role.grants() == null ? List.of() : role.grants();
            if (grants.size() > MAX_GRANTS_PER_ROLE) {
                throw new ValidationException("Role " + role.code() + " has too many grants");
            }
            for (String grant : grants) {
                if (grant == null || !GRANT.matcher(grant).matches()) {
                    throw new ValidationException("Invalid grant '" + grant + "' on role " + role.code());
                }
            }
        }
        return bundle;
    }

    // ── preview ─────────────────────────────────────────────────────────────

    /**
     * Computes what importing {@code bundle} would do, without writing.
     *
     * @param callerRoleCodes the importing user's roles, so an import that would remove their own access to
     *                        role management is refused
     */
    @Transactional(readOnly = true)
    public RoleSyncPreviewResponse preview(RoleSyncBundle bundle, Mode mode, String username,
            Set<String> callerRoleCodes) {
        purgeExpired();
        Plan plan = plan(bundle, mode, callerRoleCodes);
        String token = null;
        if (plan.errors.isEmpty()) {
            token = UUID.randomUUID().toString();
            previews.put(token, new StoredPreview(username, bundle, mode, Set.copyOf(callerRoleCodes),
                    Instant.now(clock).plus(TOKEN_TTL)));
        }
        return plan.toResponse(token, mode, bundle, targetSchemaVersion());
    }

    // ── apply ───────────────────────────────────────────────────────────────

    /** Redoes the previewed plan against the current data and writes it, all or nothing. */
    @Transactional
    public RoleSyncApplyResponse apply(String token, String username) {
        purgeExpired();
        StoredPreview stored = token == null ? null : previews.remove(token);
        if (stored == null || !stored.username().equals(username)) {
            throw new ValidationException("The import preview expired or was not found. Run the preview again.");
        }
        Plan plan = plan(stored.bundle(), stored.mode(), stored.callerRoleCodes());
        if (!plan.errors.isEmpty()) {
            throw new ValidationException(String.join(" ", plan.errors));
        }

        Map<String, AuthEntityOperation> catalogue = catalogue();
        int created = 0;
        int updated = 0;
        int added = 0;
        int removed = 0;
        List<String> skipped = new ArrayList<>();

        for (Planned planned : plan.roles) {
            RolePlan view = planned.view();
            switch (view.status()) {
                case "SKIPPED" -> skipped.add(view.code());
                case "UNCHANGED" -> {
                    // nothing to write
                }
                default -> {
                    AuthRole role;
                    if ("CREATE".equals(view.status())) {
                        RoleSyncBundle.RoleEntry entry = planned.entry();
                        role = roleRepository.save(AuthRole.builder()
                                .roleCode(entry.code())
                                .roleDisplayName(entry.displayName())
                                .roleDescription(entry.description())
                                .roleType(entry.type())
                                .isActive(entry.isActive() != null ? entry.isActive() : Boolean.TRUE)
                                .build());
                        created++;
                    } else {
                        role = roleRepository.findByRoleCode(view.code())
                                .orElseThrow(() -> new ValidationException("Role disappeared: " + view.code()));
                        applyMetadata(role, planned.entry());
                        updated++;
                    }
                    for (String grant : view.added()) {
                        roleEntityOperationRepository.save(AuthRoleEntityOperation.builder()
                                .role(role)
                                .entityOperation(catalogue.get(grant))
                                .build());
                        added++;
                    }
                    if (!view.removed().isEmpty()) {
                        Set<String> toRemove = new HashSet<>(view.removed());
                        for (AuthRoleEntityOperation mapping : roleEntityOperationRepository
                                .findByRole_RoleId(role.getRoleId())) {
                            if (toRemove.contains(code(mapping))) {
                                roleEntityOperationRepository.delete(mapping);
                                removed++;
                            }
                        }
                    }
                }
            }
        }
        principalLoader.evictAll();
        log.info("Role sync applied by {} ({}): {} role(s) created, {} updated, {} grant(s) added, {} removed, "
                + "{} skipped", username, stored.mode(), created, updated, added, removed, skipped.size());
        return new RoleSyncApplyResponse(created, updated, added, removed, skipped);
    }

    // ── planning ────────────────────────────────────────────────────────────

    private Plan plan(RoleSyncBundle bundle, Mode mode, Set<String> callerRoleCodes) {
        Plan plan = new Plan();
        Map<String, AuthEntityOperation> catalogue = catalogue();
        Set<String> catalogueCodes = catalogue.keySet();

        Map<String, AuthRole> exact = new HashMap<>();
        Map<String, String> byLowerCase = new HashMap<>();
        for (AuthRole role : roleRepository.findAll()) {
            exact.put(role.getRoleCode(), role);
            byLowerCase.put(role.getRoleCode().toLowerCase(Locale.ROOT), role.getRoleCode());
        }
        Map<String, Set<String>> currentGrants = new HashMap<>();
        Map<String, Set<String>> finalGrants = new HashMap<>();

        for (RoleSyncBundle.RoleEntry entry : bundle.roles()) {
            TreeSet<String> wanted = new TreeSet<>(entry.grants() == null ? List.<String>of() : entry.grants());
            TreeSet<String> known = wanted.stream().filter(catalogueCodes::contains)
                    .collect(Collectors.toCollection(TreeSet::new));
            TreeSet<String> unknown = wanted.stream().filter(g -> !catalogueCodes.contains(g))
                    .collect(Collectors.toCollection(TreeSet::new));
            Set<String> autoViews = PermissionRules.requiredViews(known, catalogueCodes);
            TreeSet<String> desired = new TreeSet<>(known);
            desired.addAll(autoViews);

            List<String> warnings = new ArrayList<>();
            if (!unknown.isEmpty()) {
                warnings.add(unknown.size() + " grant(s) do not exist in this environment and are skipped");
            }

            if (SupportProtection.RESTRICTED_ROLE.equalsIgnoreCase(entry.code())
                    && !SupportProtection.callerIsFullSupport()) {
                warnings.add("This role is reserved and cannot be imported");
                plan.roles.add(new Planned(entry, new RolePlan(entry.code(), "SKIPPED", List.of(), List.of(),
                        List.of(), List.of(), List.of(), warnings)));
                continue;
            }

            AuthRole target = exact.get(entry.code());
            if (target == null) {
                String clash = byLowerCase.get(entry.code().toLowerCase(Locale.ROOT));
                if (clash != null) {
                    warnings.add("This environment already has role '" + clash
                            + "', which differs only by case. Rename one of them, then import again");
                    plan.roles.add(new Planned(entry, new RolePlan(entry.code(), "SKIPPED", List.of(), List.of(),
                            List.of(), List.copyOf(unknown), List.of(), warnings)));
                    continue;
                }
                plan.roles.add(new Planned(entry, new RolePlan(entry.code(), "CREATE", List.copyOf(desired),
                        List.of(), List.copyOf(autoViews), List.copyOf(unknown), List.of(), warnings)));
                continue;
            }

            Set<String> current = currentGrants.computeIfAbsent(entry.code(), c -> grantsOf(target));
            TreeSet<String> added = desired.stream().filter(g -> !current.contains(g))
                    .collect(Collectors.toCollection(TreeSet::new));
            TreeSet<String> removed = mode == Mode.REPLACE
                    ? current.stream().filter(g -> !desired.contains(g))
                            .collect(Collectors.toCollection(TreeSet::new))
                    : new TreeSet<>();
            List<String> metadata = mode == Mode.REPLACE ? metadataChanges(target, entry) : List.of();
            String status = added.isEmpty() && removed.isEmpty() && metadata.isEmpty() ? "UNCHANGED" : "UPDATE";
            Set<String> after = new TreeSet<>(current);
            after.removeAll(removed);
            after.addAll(added);
            finalGrants.put(entry.code(), after);
            List<String> shownViews = autoViews.stream().filter(added::contains).sorted().toList();
            plan.roles.add(new Planned(entry, new RolePlan(entry.code(), status, List.copyOf(added),
                    List.copyOf(removed), shownViews, List.copyOf(unknown), metadata, warnings)));
        }

        checkLockOut(plan, callerRoleCodes, exact, currentGrants, finalGrants);
        addFileWarnings(plan, bundle);
        return plan;
    }

    /** An import must never leave the person running it unable to manage roles. */
    private void checkLockOut(Plan plan, Set<String> callerRoleCodes, Map<String, AuthRole> exact,
            Map<String, Set<String>> currentGrants, Map<String, Set<String>> finalGrants) {
        // A full support account holds everything without a role, so no import can lock it out.
        if (callerRoleCodes == null || callerRoleCodes.isEmpty() || SupportProtection.callerIsFullSupport()) {
            return;
        }
        Set<String> held = new HashSet<>();
        for (String code : callerRoleCodes) {
            Set<String> after = finalGrants.get(code);
            if (after == null) {
                AuthRole role = exact.get(code);
                after = role == null ? Set.of()
                        : currentGrants.computeIfAbsent(code, c -> grantsOf(role));
            }
            held.addAll(after);
        }
        if (!held.contains(MANAGE_VIEW) || !held.contains(MANAGE_WRITE)) {
            plan.errors.add("This import would remove your own access to role management ("
                    + MANAGE_VIEW + " and " + MANAGE_WRITE + "). Keep those grants on one of your roles.");
        }
    }

    private void addFileWarnings(Plan plan, RoleSyncBundle bundle) {
        if (bundle.checksum() != null && !bundle.checksum().equals(checksum(bundle.roles()))) {
            plan.warnings.add("The file was changed after it was exported (checksum mismatch).");
        }
        String target = targetSchemaVersion();
        String source = bundle.source() == null ? null : bundle.source().schemaVersion();
        if (source != null && target != null && compareVersions(source, target) > 0) {
            plan.warnings.add("The file comes from schema version " + source + " but this environment is at "
                    + target + ". Deploy the newer migrations first, or grants for new permissions are skipped.");
        }
    }

    private List<String> metadataChanges(AuthRole role, RoleSyncBundle.RoleEntry entry) {
        List<String> changes = new ArrayList<>();
        if (entry.displayName() != null && !entry.displayName().equals(role.getRoleDisplayName())) {
            changes.add("display name");
        }
        if (entry.description() != null && !entry.description().equals(role.getRoleDescription())) {
            changes.add("description");
        }
        if (entry.type() != null && !entry.type().equals(role.getRoleType())) {
            changes.add("type");
        }
        if (entry.isActive() != null && !entry.isActive().equals(role.getIsActive())) {
            changes.add("active flag");
        }
        return changes;
    }

    private void applyMetadata(AuthRole role, RoleSyncBundle.RoleEntry entry) {
        if (entry.displayName() != null) {
            role.setRoleDisplayName(entry.displayName());
        }
        if (entry.description() != null) {
            role.setRoleDescription(entry.description());
        }
        if (entry.type() != null) {
            role.setRoleType(entry.type());
        }
        if (entry.isActive() != null) {
            role.setIsActive(entry.isActive());
        }
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private Map<String, AuthEntityOperation> catalogue() {
        Map<String, AuthEntityOperation> map = new HashMap<>();
        for (AuthEntityOperation eo : entityOperationRepository.findAll()) {
            if (Boolean.TRUE.equals(eo.getIsActive())) {
                map.put(eo.getEntity().getEntityCode() + ":" + eo.getOperation().getOperationName(), eo);
            }
        }
        return map;
    }

    private Set<String> grantsOf(AuthRole role) {
        return roleEntityOperationRepository.findByRole_RoleId(role.getRoleId()).stream()
                .map(RolePermissionSyncService::code)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static String code(AuthRoleEntityOperation mapping) {
        return mapping.getEntityOperation().getEntity().getEntityCode() + ":"
                + mapping.getEntityOperation().getOperation().getOperationName();
    }

    private String environmentName() {
        String[] profiles = environment.getActiveProfiles();
        return profiles.length > 0 ? profiles[0] : "default";
    }

    String targetSchemaVersion() {
        try {
            return jdbcTemplate.queryForObject(
                    "SELECT version FROM flyway_schema_history WHERE success = true AND version IS NOT NULL "
                            + "ORDER BY installed_rank DESC LIMIT 1", String.class);
        } catch (Exception e) {
            return null;
        }
    }

    static int compareVersions(String a, String b) {
        String[] left = a.split("\\.");
        String[] right = b.split("\\.");
        for (int i = 0; i < Math.max(left.length, right.length); i++) {
            int l = i < left.length ? parse(left[i]) : 0;
            int r = i < right.length ? parse(right[i]) : 0;
            if (l != r) {
                return Integer.compare(l, r);
            }
        }
        return 0;
    }

    private static int parse(String part) {
        try {
            return Integer.parseInt(part.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Stable across JSON formatting, so a re-saved but unedited file still matches. */
    static String checksum(List<RoleSyncBundle.RoleEntry> roles) {
        StringBuilder canonical = new StringBuilder();
        roles.stream().sorted(Comparator.comparing(RoleSyncBundle.RoleEntry::code)).forEach(r -> {
            canonical.append(r.code()).append('|')
                    .append(Objects.toString(r.displayName(), "")).append('|')
                    .append(Objects.toString(r.description(), "")).append('|')
                    .append(Objects.toString(r.type(), "")).append('|')
                    .append(Boolean.TRUE.equals(r.isActive())).append('|')
                    .append(String.join(",", new TreeSet<>(r.grants() == null ? List.<String>of() : r.grants())))
                    .append('\n');
        });
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private void purgeExpired() {
        Instant now = Instant.now(clock);
        previews.values().removeIf(p -> p.expiresAt().isBefore(now));
    }

    // ── internal types ──────────────────────────────────────────────────────

    private record StoredPreview(String username, RoleSyncBundle bundle, Mode mode, Set<String> callerRoleCodes,
            Instant expiresAt) {
    }

    private record Planned(RoleSyncBundle.RoleEntry entry, RolePlan view) {
    }

    private static final class Plan {
        final List<Planned> roles = new ArrayList<>();
        final List<String> errors = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();

        RoleSyncPreviewResponse toResponse(String token, Mode mode, RoleSyncBundle bundle, String targetVersion) {
            int create = 0;
            int update = 0;
            int unchanged = 0;
            int skipped = 0;
            int added = 0;
            int removed = 0;
            for (Planned planned : roles) {
                RolePlan view = planned.view();
                switch (view.status()) {
                    case "CREATE" -> create++;
                    case "UPDATE" -> update++;
                    case "SKIPPED" -> skipped++;
                    default -> unchanged++;
                }
                added += view.added().size();
                removed += view.removed().size();
            }
            List<String> allWarnings = new ArrayList<>(warnings);
            roles.stream().filter(p -> "SKIPPED".equals(p.view().status()))
                    .forEach(p -> allWarnings.add("Role " + p.view().code() + " was skipped"));
            return new RoleSyncPreviewResponse(
                    token,
                    mode.name(),
                    !errors.isEmpty(),
                    List.copyOf(errors),
                    List.copyOf(allWarnings),
                    bundle.source() == null ? null : bundle.source().env(),
                    bundle.source() == null ? null : bundle.source().schemaVersion(),
                    targetVersion,
                    new Summary(create, update, unchanged, skipped, added, removed),
                    roles.stream().map(Planned::view).toList());
        }
    }
}
