package com.jeevantech.payroll.security;

import com.jeevantech.payroll.entity.auth.AuthRole;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.auth.SupportLevel;
import com.jeevantech.payroll.entity.auth.UserType;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SupportProtectionTest {

    private final AuthUser supportAccount = AuthUser.builder()
            .userId(5).username("support.one").passwordHash("x")
            .userType(UserType.SUPPORT).supportLevel(SupportLevel.FULL).build();
    private final AuthUser employeeAccount = AuthUser.builder()
            .userId(9).username("worker@example.test").passwordHash("x").build();
    private final AuthRole supportRole = AuthRole.builder().roleId(3).roleCode("SUPPORT_RESTRICTED").build();
    private final AuthRole companyRole = AuthRole.builder().roleId(1).roleCode("SUPER_ADMIN").build();

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    private static void signIn(AuthUser user) {
        // A company admin holds every permission and SUPER_ADMIN, and that must not matter.
        UserPrincipal principal = UserPrincipal.create(user,
                List.of("ROLE_SUPER_ADMIN", "WEBSITE_SETTINGS:UPDATE"));
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    @Test
    @DisplayName("to a company admin, support accounts and the support role do not exist")
    void hiddenFromCompanyAdmin() {
        signIn(employeeAccount);

        assertThat(SupportProtection.canSee(supportAccount)).isFalse();
        assertThat(SupportProtection.canSee(supportRole)).isFalse();
        assertThat(SupportProtection.canSee(companyRole)).isTrue();
        assertThatThrownBy(() -> SupportProtection.requireEmployeeAccount(supportAccount))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> SupportProtection.requireAssignable(List.of(companyRole, supportRole)))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatCode(() -> SupportProtection.requireEmployeeAccount(employeeAccount)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("full support sees both, but the company screens still cannot change them")
    void fullSupportSeesButChangesElsewhere() {
        signIn(supportAccount);

        assertThat(SupportProtection.canSee(supportRole)).isTrue();
        assertThatThrownBy(() -> SupportProtection.requireEmployeeAccount(supportAccount))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> SupportProtection.requireAssignable(List.of(supportRole)))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("restricted support sees itself and no other support account or the support role")
    void restrictedSupportSeesOnlyItself() {
        AuthUser restricted = AuthUser.builder().userId(6).username("support.two").passwordHash("x")
                .userType(UserType.SUPPORT).supportLevel(SupportLevel.RESTRICTED).build();
        signIn(restricted);

        assertThat(SupportProtection.canSee(restricted)).isTrue();
        assertThat(SupportProtection.canSee(supportAccount)).isFalse();
        assertThat(SupportProtection.canSee(supportRole)).isFalse();
    }

    @Test
    @DisplayName("with nobody signed in nothing is visible")
    void nobodySignedIn() {
        assertThat(SupportProtection.canSee(supportAccount)).isFalse();
        assertThat(SupportProtection.canSee(supportRole)).isFalse();
    }
}
