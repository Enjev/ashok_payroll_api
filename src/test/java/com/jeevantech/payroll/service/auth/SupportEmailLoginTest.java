package com.jeevantech.payroll.service.auth;

import com.jeevantech.payroll.dto.request.auth.LoginRequest;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.auth.UserType;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Which username the password is checked against for what was typed in the login box. */
@ExtendWith(MockitoExtension.class)
class SupportEmailLoginTest {

    @Mock
    private AuthUserRepository userRepository;

    @Mock
    private AuthenticationManager authenticationManager;

    @InjectMocks
    private AuthService authService;

    @Test
    void supportEmailSignsInAsThatAccount() {
        when(userRepository.findByUserTypeAndEmailIgnoreCase(UserType.SUPPORT, "help@example.com"))
                .thenReturn(Optional.of(AuthUser.builder().username("support-one").build()));

        assertEquals("support-one", nameCheckedFor("help@example.com"));
    }

    @Test
    void usernameIsUsedAsTyped() {
        when(userRepository.existsByUsername("admin@example.com")).thenReturn(true);

        assertEquals("admin@example.com", nameCheckedFor("admin@example.com"));
    }

    @Test
    void unknownNameIsPassedOnUnchanged() {
        when(userRepository.findByUserTypeAndEmailIgnoreCase(UserType.SUPPORT, "nobody@example.com"))
                .thenReturn(Optional.empty());

        assertEquals("nobody@example.com", nameCheckedFor("nobody@example.com"));
    }

    /** Stops at the password check, which is all these cases are about. */
    private String nameCheckedFor(String typed) {
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("stop"));
        LoginRequest request = new LoginRequest();
        request.setUsername(typed);
        request.setPassword("irrelevant");

        assertThrows(BadCredentialsException.class, () -> authService.login(request));

        ArgumentCaptor<Authentication> token = ArgumentCaptor.forClass(Authentication.class);
        verify(authenticationManager).authenticate(token.capture());
        return token.getValue().getName();
    }
}
