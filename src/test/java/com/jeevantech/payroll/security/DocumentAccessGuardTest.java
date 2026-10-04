package com.jeevantech.payroll.security;

import com.jeevantech.payroll.service.employee.EmployeeScopeResolver;
import com.jeevantech.payroll.service.storage.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Who may read a stored object. JDBC, storage and the scope resolver are mocked: no database. */
@DisplayName("DocumentAccessGuard")
class DocumentAccessGuardTest {

    private static final String PREFIX = "https://cdn.example.com/";

    private JdbcTemplate jdbc;
    private FileStorageService storage;
    private EmployeeScopeResolver scopeResolver;
    private DocumentAccessGuard guard;

    /** "table.column" -> key -> owner emp_nos (owned columns) / presence (shared columns). */
    private final Map<String, Map<String, List<String>>> data = new HashMap<>();
    private boolean dbDown;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        storage = mock(FileStorageService.class);
        scopeResolver = mock(EmployeeScopeResolver.class);

        // Same contract as FileStorageService.toObjectKey: plain keys pass, known-host URLs are
        // reduced to the key, unknown hosts and blanks give null.
        when(storage.toObjectKey(anyString())).thenAnswer(inv -> {
            String v = inv.getArgument(0);
            if (v.isBlank()) return null;
            if (!v.startsWith("http://") && !v.startsWith("https://")) return v;
            if (!v.contains(PREFIX)) return null;
            String rest = v.substring(v.indexOf(PREFIX) + PREFIX.length());
            int q = rest.indexOf('?');
            return q >= 0 ? rest.substring(0, q) : rest;
        });

        Pattern owned = Pattern.compile("SELECT DISTINCT (\\w+) FROM (\\w+) WHERE \\((\\w+) =");
        Pattern shared = Pattern.compile("SELECT 1 FROM (\\w+) WHERE \\((\\w+) =");
        // The guard only calls queryForList(sql, type, key, key, key); answer it from the in-memory tables.
        jdbc = mock(JdbcTemplate.class, inv -> {
            if (!inv.getMethod().getName().equals("queryForList")) return null;
            Object[] a = inv.getArguments();
            if (dbDown) throw new org.springframework.dao.DataAccessResourceFailureException("down");
            String sql = (String) a[0];
            String key = (String) a[2];
            Matcher m = owned.matcher(sql);
            if (m.find()) {
                return new ArrayList<>(data.getOrDefault(m.group(2) + "." + m.group(3), Map.of()).getOrDefault(key, List.of()));
            }
            m = shared.matcher(sql);
            if (m.find()) {
                boolean present = data.getOrDefault(m.group(1) + "." + m.group(2), Map.of()).containsKey(key);
                return present ? new ArrayList<>(List.of(1)) : new ArrayList<Integer>();
            }
            return new ArrayList<>();
        });

        guard = new DocumentAccessGuard(jdbc, storage, scopeResolver);
    }

    private void owned(String table, String column, String key, String... owners) {
        data.computeIfAbsent(table + "." + column, k -> new HashMap<>()).put(key, List.of(owners));
    }

    private static Authentication caller(String empNo, String... authorities) {
        UserPrincipal p = new UserPrincipal(1, "user", "x", empNo, true, true, 1,
                java.util.Arrays.stream(authorities).map(SimpleGrantedAuthority::new).toList());
        return new UsernamePasswordAuthenticationToken(p, null, p.getAuthorities());
    }

    @Test
    @DisplayName("the owner may read their own document")
    void ownerAllowed() {
        owned("emp_kyc_detail", "attachment", "documents/a1.pdf", "E1");
        assertThat(guard.canRead(caller("E1"), "documents/a1.pdf")).isTrue();
    }

    @Test
    @DisplayName("another employee is refused")
    void otherEmployeeRefused() {
        owned("emp_kyc_detail", "attachment", "documents/a1.pdf", "E1");
        assertThat(guard.canRead(caller("E2", "EMPLOYEE:VIEW_OWN"), "documents/a1.pdf")).isFalse();
        assertThatThrownBy(() -> guard.assertCanRead(caller("E2"), "documents/a1.pdf"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("EMPLOYEE:VIEW_ALL (and VIEW_DETAIL) may read any employee's document")
    void viewAllAllowed() {
        owned("emp_bank_detail", "passbook_image", "employee-photos/p.jpg", "E1");
        assertThat(guard.canRead(caller("HR", "EMPLOYEE:VIEW_ALL"), "employee-photos/p.jpg")).isTrue();
        assertThat(guard.canRead(caller("HR2", "EMPLOYEE:VIEW_DETAIL"), "employee-photos/p.jpg")).isTrue();
    }

    @Test
    @DisplayName("a scoped viewer is allowed only when EmployeeScopeResolver.canView says so")
    void scopedViewerFollowsResolver() {
        owned("emp_kyc_detail", "attachment", "documents/a1.pdf", "E1");
        Authentication branchViewer = caller("M1", "EMPLOYEE:VIEW_BRANCHWISE");

        when(scopeResolver.canView("E1")).thenReturn(true);
        assertThat(guard.canRead(branchViewer, "documents/a1.pdf")).isTrue();

        when(scopeResolver.canView("E1")).thenReturn(false);
        assertThat(guard.canRead(branchViewer, "documents/a1.pdf")).isFalse();
    }

    @Test
    @DisplayName("a caller without a scoped view authority never reaches the resolver (it fails open for them)")
    void resolverNotConsultedWithoutScopedAuthority() {
        owned("emp_kyc_detail", "attachment", "documents/a1.pdf", "E1");
        when(scopeResolver.canView("E1")).thenReturn(true);
        assertThat(guard.canRead(caller("E2", "EMPLOYEE:VIEW_OWN"), "documents/a1.pdf")).isFalse();
        verify(scopeResolver, never()).canView(anyString());
    }

    @Test
    @DisplayName("shared assets (employee photo, company logo, shared folders) are readable by any authenticated caller")
    void sharedAssets() {
        owned("emp_master", "photo", "employee-photos/face.jpg", "E1");
        owned("master_company", "logo", "misc/logo.png");
        Authentication anyone = caller("E9");
        assertThat(guard.canRead(anyone, "employee-photos/face.jpg")).isTrue();
        assertThat(guard.canRead(anyone, "misc/logo.png")).isTrue();
        assertThat(guard.canRead(anyone, "company-logos/x.png")).isTrue();
        // a photo that is ALSO an owned document is still shared: photo is checked first
        assertThat(guard.canRead(anyone, PREFIX + "employee-photos/face.jpg?sig=abc")).isTrue();
    }

    @Test
    @DisplayName("an unauthenticated caller is refused, even for a shared asset")
    void unauthenticatedRefused() {
        assertThat(guard.canRead(null, "company-logos/x.png")).isFalse();
        Authentication notAuth = new UsernamePasswordAuthenticationToken("anon", null);
        notAuth.setAuthenticated(false);
        assertThat(guard.canRead(notAuth, "company-logos/x.png")).isFalse();
    }

    @Test
    @DisplayName("blank, '..', backslash and unknown-host keys are refused, even for VIEW_ALL")
    void malformedKeysRefused() {
        Authentication admin = caller("HR", "EMPLOYEE:VIEW_ALL");
        assertThat(guard.canRead(admin, null)).isFalse();
        assertThat(guard.canRead(admin, "")).isFalse();
        assertThat(guard.canRead(admin, "   ")).isFalse();
        assertThat(guard.canRead(admin, "documents/../secrets.txt")).isFalse();
        assertThat(guard.canRead(admin, "company-logos/../../etc/passwd")).isFalse();
        assertThat(guard.canRead(admin, "documents\\a.pdf")).isFalse();
        assertThat(guard.canRead(admin, "https://evil.example.org/documents/a.pdf")).isFalse();
        assertThat(guard.canRead(admin, "x".repeat(600))).isFalse();
    }

    @Test
    @DisplayName("a URL of the storage host resolves to its key and is checked like the key")
    void knownHostUrl() {
        owned("emp_kyc_detail", "attachment", "documents/a1.pdf", "E1");
        assertThat(guard.canRead(caller("E1"), PREFIX + "documents/a1.pdf?X-Amz-Signature=zzz")).isTrue();
        assertThat(guard.canRead(caller("E2"), PREFIX + "documents/a1.pdf?X-Amz-Signature=zzz")).isFalse();
    }

    @Test
    @DisplayName("a key with no determinable owner needs EMPLOYEE:VIEW_ALL")
    void unknownOwnerNeedsViewAll() {
        assertThat(guard.canRead(caller("E1"), "documents/orphan.pdf")).isFalse();
        assertThat(guard.canRead(caller("M1", "EMPLOYEE:VIEW_BRANCHWISE", "EMPLOYEE:VIEW_DETAIL"), "documents/orphan.pdf")).isFalse();
        assertThat(guard.canRead(caller("HR", "EMPLOYEE:VIEW_ALL"), "documents/orphan.pdf")).isTrue();
    }

    @Test
    @DisplayName("a just-uploaded, unlinked file is readable by its uploader only")
    void recentUploadBelongsToUploader() {
        Authentication uploader = caller("E1");
        guard.recordUpload("documents/new.pdf", uploader);
        assertThat(guard.canRead(uploader, "documents/new.pdf")).isTrue();
        assertThat(guard.canRead(caller("E2"), "documents/new.pdf")).isFalse();
    }

    @Test
    @DisplayName("a key shared by several employees needs access to every one of them")
    void multipleOwnersNeedAll() {
        owned("emp_personal_file_report", "storage_key", "reports/bulk.zip", "E1", "E2");
        assertThat(guard.canRead(caller("E1"), "reports/bulk.zip")).isFalse();
        assertThat(guard.canRead(caller("HR", "EMPLOYEE:VIEW_ALL"), "reports/bulk.zip")).isTrue();
    }

    @Test
    @DisplayName("a database failure never opens access")
    void databaseErrorDoesNotOpenAccess() {
        dbDown = true;
        // owners cannot be resolved -> treated as unknown owner -> VIEW_ALL only
        assertThat(guard.canRead(caller("E1"), "documents/a1.pdf")).isFalse();
    }
}
