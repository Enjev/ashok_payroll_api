package com.jeevantech.payroll.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jeevantech.payroll.service.employee.EmployeeScopeResolver;
import com.jeevantech.payroll.service.storage.FileStorageService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Decides whether the caller may read a stored object (by key or by a URL issued for it).
 *
 * <p>Storage keys are {@code folder/uuid.ext} and carry NO employee id, and the folder is not a
 * reliable hint (production has passbook scans under {@code employee-photos/} and
 * {@code documents/}). Ownership is therefore resolved from the database: each table column that
 * stores a key is searched, and the row's {@code emp_no} is the owner.
 *
 * <p>Rules, in order:
 * <ol>
 *   <li>Blank key, path traversal, or a URL of an unknown host: denied.</li>
 *   <li>Shared assets, readable by any authenticated caller: a key that is some employee's profile
 *       photo ({@code emp_master.photo}) or the company logo ({@code master_company.logo}), or that
 *       sits under a shared prefix ({@link #SHARED_PREFIXES}).</li>
 *   <li>Owned documents: allowed for the owner, for {@code EMPLOYEE:VIEW_ALL} /
 *       {@code EMPLOYEE:VIEW_DETAIL}, and for branch/division/department-scoped viewers when the
 *       owner is inside their scope.</li>
 *   <li>Owner not determinable (unlinked or unknown key, or a generated multi-employee export):
 *       only {@code EMPLOYEE:VIEW_ALL}.</li>
 * </ol>
 * A just-uploaded file that is not yet linked to a record is attributed to its uploader for an
 * hour via {@link #recordUpload}, so the uploader can preview it before saving the form.
 */
@Slf4j
@Component("documentAccessGuard")
public class DocumentAccessGuard {

    private static final String VIEW_ALL = "EMPLOYEE:VIEW_ALL";
    private static final Set<String> FULL_ACCESS = Set.of(VIEW_ALL, "EMPLOYEE:VIEW_DETAIL");
    private static final Set<String> SCOPED_ACCESS = Set.of(
            "EMPLOYEE:VIEW_BRANCHWISE", "EMPLOYEE:VIEW_DIVISIONWISE", "EMPLOYEE:VIEW_DEPARTMENTWISE");

    /** Key prefixes that hold non-personal, app-wide assets. Add here when a new shared folder appears. */
    private static final List<String> SHARED_PREFIXES = List.of(
            "company-logos/", "branch-logos/", "logos/", "report-assets/", "assets/", "public/");

    /** Columns that hold an employee-owned object key: {table, key column, owner column}. */
    private static final String[][] OWNED_COLUMNS = {
            {"emp_master", "family_photo", "emp_no"},
            {"emp_bank_detail", "passbook_image", "emp_no"},
            {"emp_kyc_detail", "attachment", "emp_no"},
            {"emp_kyc_detail", "attachment_back", "emp_no"},
            {"emp_job_detail", "certificate_upload_url", "emp_no"},
            {"emp_exit_detail", "resignation_letter_path", "emp_no"},
            {"emp_leave_request", "attachment_path", "emp_no"},
            {"emp_payslip", "pdf_url", "emp_no"},
            {"emp_performance_logs", "image_url", "emp_no"},
            {"emp_personal_file_report", "storage_key", "emp_no"},
            {"emp_poi", "file_url", "emp_no"},
    };

    /** Columns whose objects any authenticated user may read: {table, key column}. */
    private static final String[][] SHARED_COLUMNS = {
            {"emp_master", "photo"},
            {"master_company", "logo"},
    };

    private final JdbcTemplate jdbc;
    private final FileStorageService storage;
    private final EmployeeScopeResolver scopeResolver;

    /** Positive ownership results only; an unknown key is never cached so a later link is seen at once. */
    private final Cache<String, Set<String>> ownerCache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofSeconds(60)).maximumSize(20_000).build();
    private final Cache<String, Boolean> sharedCache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofSeconds(60)).maximumSize(20_000).build();
    private final Cache<String, String> recentUploads = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofHours(1)).maximumSize(10_000).build();

    public DocumentAccessGuard(JdbcTemplate jdbc, FileStorageService storage,
                               EmployeeScopeResolver scopeResolver) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.scopeResolver = scopeResolver;
    }

    /** Remember who uploaded a key, until it is linked to a record. */
    public void recordUpload(String storedValue, Authentication auth) {
        String key = normalise(storedValue);
        String empNo = empNoOf(auth);
        if (key != null && empNo != null) {
            recentUploads.put(key, empNo);
        }
    }

    /** @throws AccessDeniedException (-> 403) when the caller may not read the object. */
    public void assertCanRead(Authentication auth, String storedValue) {
        if (!canRead(auth, storedValue)) {
            log.warn("Stored-document access denied: user={}", auth != null ? auth.getName() : null);
            throw new AccessDeniedException("You do not have permission to access this file.");
        }
    }

    public boolean canRead(Authentication auth, String storedValue) {
        if (auth == null || !auth.isAuthenticated()) {
            return false;
        }
        String key = normalise(storedValue);
        if (key == null) {
            return false;
        }
        if (isShared(key)) {
            return true;
        }
        Set<String> owners = resolveOwners(key);
        if (owners.isEmpty()) {
            return hasAuthority(auth, VIEW_ALL);
        }
        for (String owner : owners) {
            if (!mayAccessEmployee(auth, owner)) {
                return false;
            }
        }
        return true;
    }

    private boolean mayAccessEmployee(Authentication auth, String ownerEmpNo) {
        String self = empNoOf(auth);
        if (self != null && self.equals(ownerEmpNo)) {
            return true;
        }
        for (String a : FULL_ACCESS) {
            if (hasAuthority(auth, a)) {
                return true;
            }
        }
        // canView() fails OPEN for a caller with no EMPLOYEE view authority, so only ask it
        // when the caller really holds one of the scoped view authorities.
        for (String a : SCOPED_ACCESS) {
            if (hasAuthority(auth, a)) {
                return scopeResolver.canView(ownerEmpNo);
            }
        }
        return false;
    }

    private boolean isShared(String key) {
        for (String p : SHARED_PREFIXES) {
            if (key.startsWith(p)) {
                return true;
            }
        }
        Boolean cached = sharedCache.getIfPresent(key);
        if (cached != null) {
            return cached;
        }
        boolean shared = false;
        for (String[] c : SHARED_COLUMNS) {
            if (exists(c[0], c[1], key)) {
                shared = true;
                break;
            }
        }
        if (shared) {
            sharedCache.put(key, true);
        }
        return shared;
    }

    private Set<String> resolveOwners(String key) {
        Set<String> cached = ownerCache.getIfPresent(key);
        if (cached != null) {
            return cached;
        }
        Set<String> owners = new LinkedHashSet<>();
        for (String[] c : OWNED_COLUMNS) {
            owners.addAll(matches(c[0], c[1], c[2], key));
        }
        if (owners.isEmpty()) {
            String uploader = recentUploads.getIfPresent(key);
            if (uploader != null) {
                owners.add(uploader);
            }
        } else {
            ownerCache.put(key, owners);
        }
        return owners;
    }

    // Table and column names come from the constants above, never from the request; the key is bound.
    private static final String MATCH = "(%1$s = ? OR right(split_part(%1$s, '?', 1), length(?) + 1) = '/' || ?)";

    private List<String> matches(String table, String column, String ownerColumn, String key) {
        try {
            return jdbc.queryForList("SELECT DISTINCT " + ownerColumn + " FROM " + table
                    + " WHERE " + MATCH.formatted(column) + " AND " + ownerColumn + " IS NOT NULL",
                    String.class, key, key, key);
        } catch (DataAccessException e) {
            log.warn("Document owner lookup failed on {}.{}: {}", table, column, e.getClass().getSimpleName());
            return List.of();
        }
    }

    private boolean exists(String table, String column, String key) {
        try {
            return !jdbc.queryForList("SELECT 1 FROM " + table + " WHERE " + MATCH.formatted(column) + " LIMIT 1",
                    Integer.class, key, key, key).isEmpty();
        } catch (DataAccessException e) {
            log.warn("Shared-asset lookup failed on {}.{}: {}", table, column, e.getClass().getSimpleName());
            return false;
        }
    }

    private String normalise(String storedValue) {
        String key = storage.toObjectKey(storedValue);
        if (key == null || key.isBlank()) {
            return null;
        }
        int q = key.indexOf('?');
        if (q >= 0) {
            key = key.substring(0, q);
        }
        if (key.startsWith("/")) {
            key = key.substring(1);
        }
        if (key.isBlank() || key.contains("..") || key.contains("\\") || key.length() > 512) {
            return null;
        }
        return key;
    }

    private static String empNoOf(Authentication auth) {
        if (auth != null && auth.getPrincipal() instanceof UserPrincipal p) {
            return p.getEmpNo();
        }
        return null;
    }

    private static boolean hasAuthority(Authentication auth, String authority) {
        for (GrantedAuthority g : auth.getAuthorities()) {
            if (authority.equals(g.getAuthority())) {
                return true;
            }
        }
        return false;
    }
}
