package com.jeevantech.payroll.security;

import com.jeevantech.payroll.dto.response.auth.PermissionResponse;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.service.auth.UserManagementService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Authentication without the permission graph.
 *
 * <p>Every request reloaded the user by joining roles x legacy permissions x entity-operations: a
 * SUPER_ADMIN with 35 legacy and 416 catalogue permissions came back as 14,560 rows, about three
 * seconds a request against the remote database. And the login token carried a copy of all 450
 * permissions nothing read, 12 KB, past Tomcat's 8 KB header limit, so every call after login failed.
 */
@DisplayName("Authentication — light per-request load and a small token")
class LightweightAuthTest {

    private static final String SECRET = "a-test-secret-that-is-long-enough-for-hmac-sha-512-signing-0123456789";

    private static AuthUser user(boolean active) {
        AuthUser u = new AuthUser();
        u.setUserId(1);
        u.setUsername("madhu@jeevantech.in");
        u.setPasswordHash("x");
        u.setIsActive(active);
        u.setCanLogin(true);
        u.setSessionVersion(308);
        u.setEmployee(EmpMaster.builder().empNo("ADMIN001").build());
        return u;
    }

    private static List<String> manyAuthorities() {
        List<String> a = new ArrayList<>(List.of("ROLE_SUPER_ADMIN", "VIEW_USERS", "MANAGE_ROLES"));
        for (int i = 0; i < 416; i++) a.add("ENTITY_NUMBER_" + i + ":VIEW_DEPARTMENTWISE");
        return a;
    }

    @Test
    @DisplayName("each request loads the user and the authority names, never the permission graph")
    void aRequestLoadsAuthorityNames() {
        AuthUserRepository repo = mock(AuthUserRepository.class);
        when(repo.findByUsernameWithEmployee("madhu@jeevantech.in")).thenReturn(Optional.of(user(true)));
        when(repo.findAuthorityNames(1)).thenReturn(List.of("ROLE_SUPER_ADMIN", "ATTENDANCE:ADMIN", "VIEW_USERS"));

        UserDetails details = new CustomUserDetailsService(repo).loadUserByUsername("madhu@jeevantech.in");

        assertThat(details.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("ROLE_SUPER_ADMIN", "ATTENDANCE:ADMIN", "VIEW_USERS");
        assertThat(((UserPrincipal) details).getEmpNo()).isEqualTo("ADMIN001");
        verify(repo, never()).findByUsernameWithRolesAndPermissions(Mockito.anyString());
    }

    @Test
    @DisplayName("an inactive user is still refused")
    void anInactiveUserIsRefused() {
        AuthUserRepository repo = mock(AuthUserRepository.class);
        when(repo.findByUsernameWithEmployee("madhu@jeevantech.in")).thenReturn(Optional.of(user(false)));

        assertThatThrownBy(() -> new CustomUserDetailsService(repo).loadUserByUsername("madhu@jeevantech.in"))
                .isInstanceOf(UsernameNotFoundException.class);
    }

    @Test
    @DisplayName("the login token carries no permission list, so it stays small however many there are")
    void theTokenHasNoAuthorities() {
        JwtTokenProvider provider = new JwtTokenProvider();
        ReflectionTestUtils.setField(provider, "jwtSecret", SECRET);
        ReflectionTestUtils.setField(provider, "jwtExpirationMs", 3_600_000L);
        provider.init();

        UserPrincipal principal = UserPrincipal.create(user(true), manyAuthorities());
        String token = provider.generateAccessToken("madhu@jeevantech.in", 1L, "ADMIN001",
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()), 308);

        var claims = Jwts.parser().verifyWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .build().parseSignedClaims(token).getPayload();
        assertThat(claims.get("authorities")).isNull();
        assertThat(claims.get("empNo")).isEqualTo("ADMIN001");
        assertThat(claims.get("sessionVersion")).isEqualTo(308);
        assertThat(token.length()).as("was about 12,000 characters with 419 permissions").isLessThan(1_000);
        assertThat(provider.getUsernameFromToken(token)).isEqualTo("madhu@jeevantech.in");
    }

    @Test
    @DisplayName("the permissions screen gets the same entries from two flat queries")
    void thePermissionsScreenIsUnchanged() {
        AuthUserRepository repo = mock(AuthUserRepository.class);
        when(repo.existsById(1)).thenReturn(true);
        List<Object[]> catalogue = new ArrayList<>();
        catalogue.add(new Object[]{7, "ATTENDANCE:ADMIN", "Attendance", "ADMIN"});
        catalogue.add(new Object[]{7, "ATTENDANCE:ADMIN", "Attendance", "ADMIN"});   // granted by two roles
        catalogue.add(new Object[]{9, "LEAVE:APPLY", "Leave", "APPLY"});
        List<Object[]> legacy = new ArrayList<>();
        legacy.add(new Object[]{3, "VIEW_USERS", null, null});
        legacy.add(new Object[]{4, "LEAVE:APPLY", "Leave", "dup of a catalogue code"});
        when(repo.findCataloguePermissionRows(1)).thenReturn(catalogue);
        when(repo.findLegacyPermissionRows(1)).thenReturn(legacy);

        UserManagementService service = new UserManagementService(null, repo, null, null, null, null, null, null);
        List<PermissionResponse> perms = service.getUserPermissions(1);

        assertThat(perms).extracting(PermissionResponse::getPermCode)
                .containsExactly("ATTENDANCE:ADMIN", "LEAVE:APPLY", "VIEW_USERS");
        PermissionResponse admin = perms.get(0);
        assertThat(admin.getPermId()).isEqualTo(7);
        assertThat(admin.getPermGroup()).isEqualTo("Attendance");
        assertThat(admin.getDescription()).isEqualTo("ADMIN Attendance");
        PermissionResponse users = perms.get(2);
        assertThat(users.getPermGroup()).as("legacy with no group").isEqualTo("Legacy");
        assertThat(users.getDescription()).isEqualTo("VIEW_USERS");
        verify(repo, never()).findByIdWithRolesAndPermissions(Mockito.anyInt());
    }

    @Test
    @DisplayName("an unknown user is still a 404")
    void anUnknownUserIsNotFound() {
        AuthUserRepository repo = mock(AuthUserRepository.class);
        when(repo.existsById(99)).thenReturn(false);
        UserManagementService service = new UserManagementService(null, repo, null, null, null, null, null, null);

        assertThatThrownBy(() -> service.getUserPermissions(99))
                .hasMessageContaining("User");
    }
}
