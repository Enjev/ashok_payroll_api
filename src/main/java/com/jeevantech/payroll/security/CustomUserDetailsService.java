package com.jeevantech.payroll.security;

import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@lombok.extern.slf4j.Slf4j
public class CustomUserDetailsService implements UserDetailsService {

    private final AuthUserRepository userRepository;

    @Override
    @Transactional
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        AuthUser user = userRepository.findByUsernameWithRolesAndPermissions(username)
                .orElseThrow(() -> new UsernameNotFoundException("User not found with username: " + username));

        if (!user.getIsActive()) {
            throw new UsernameNotFoundException("User account is inactive");
        }

        log.info("Loading user details for: {}", username);
        if (user.getRoles().isEmpty()) {
            log.warn("User has NO roles assigned: {}", username);
        } else {
            user.getRoles().forEach(role -> log.info("User {} has role: {}", username, role.getRoleCode()));
        }

        return UserPrincipal.create(user);
    }

    @Transactional
    public UserDetails loadUserById(Integer userId) {
        AuthUser user = userRepository.findById(userId)
                .orElseThrow(() -> new UsernameNotFoundException("User not found with id: " + userId));

        return UserPrincipal.create(user);
    }
}
