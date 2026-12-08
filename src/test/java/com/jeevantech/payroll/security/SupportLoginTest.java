package com.jeevantech.payroll.security;

import com.jeevantech.payroll.dto.request.auth.UpdateSupportAccountRequest;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.auth.SupportLevel;
import com.jeevantech.payroll.entity.auth.UserType;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.service.auth.SupportAccountService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SupportLoginTest {

    private static AuthUser support(SupportLevel level) {
        return AuthUser.builder()
                .userId(5).username("support.one").passwordHash("x").canLogin(true)
                .userType(UserType.SUPPORT).supportLevel(level)
                .fullName("Support One").email("one@support.example.test")
                .build();
    }

    private static UserPrincipal load(AuthUserRepository repo, AuthUser user) {
        when(repo.findByUsernameWithEmployee("support.one")).thenReturn(Optional.of(user));
        return (UserPrincipal) new CustomUserDetailsService(repo).loadUserByUsername("support.one");
    }

    @Test
    @DisplayName("full support holds every permission without being granted any")
    void fullSupportHoldsEverything() {
        AuthUserRepository repo = mock(AuthUserRepository.class);
        when(repo.findAllAuthorityNames()).thenReturn(List.of("PAYSLIP:VIEW_ALL", "LEAVE:APPLY"));

        UserPrincipal principal = load(repo, support(SupportLevel.FULL));

        assertThat(principal.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("PAYSLIP:VIEW_ALL", "LEAVE:APPLY", "ROLE_SUPER_ADMIN");
        assertThat(principal.isFullSupport()).isTrue();
        assertThat(principal.getEmpNo()).isNull();
        assertThat(principal.getUserType()).isEqualTo(UserType.SUPPORT);
    }

    @Test
    @DisplayName("restricted support holds only what its role grants")
    void restrictedSupportHoldsItsRole() {
        AuthUserRepository repo = mock(AuthUserRepository.class);
        when(repo.findAuthorityNames(5)).thenReturn(List.of("ROLE_SUPPORT_RESTRICTED", "EMPLOYEE:VIEW_ALL"));

        UserPrincipal principal = load(repo, support(SupportLevel.RESTRICTED));

        assertThat(principal.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("ROLE_SUPPORT_RESTRICTED", "EMPLOYEE:VIEW_ALL");
        assertThat(principal.isFullSupport()).isFalse();
        verify(repo, never()).findAllAuthorityNames();
    }

    @Test
    @DisplayName("a full support user cannot switch off or restrict their own account")
    void cannotRemoveOwnAccess() {
        AuthUserRepository repo = mock(AuthUserRepository.class);
        when(repo.findById(5)).thenReturn(Optional.of(support(SupportLevel.FULL)));
        SupportAccountService service = new SupportAccountService(repo, null, null, null, null, null);

        UpdateSupportAccountRequest off = new UpdateSupportAccountRequest();
        off.setIsActive(false);
        UpdateSupportAccountRequest restrict = new UpdateSupportAccountRequest();
        restrict.setSupportLevel(SupportLevel.RESTRICTED);

        assertThatThrownBy(() -> service.update(5, off, 5)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.update(5, restrict, 5)).isInstanceOf(ValidationException.class);
        verify(repo, never()).save(any());
    }
}
