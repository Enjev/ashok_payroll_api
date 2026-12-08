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
        // Runs on every authenticated request, so it loads the user and the authority NAMES in two
        // small queries rather than the whole role/permission graph (see findAuthorityNames).
        AuthUser user = userRepository.findByUsernameWithEmployee(username)
                .orElseThrow(() -> new UsernameNotFoundException("User not found with username: " + username));

        if (!user.getIsActive()) {
            throw new UsernameNotFoundException("User account is inactive");
        }

        java.util.List<String> authorities;
        if (user.isFullSupport()) {
            // Worked out here, not granted: SUPER_ADMIN as well, for the few checks that ask for the role.
            authorities = new java.util.ArrayList<>(userRepository.findAllAuthorityNames());
            authorities.add("ROLE_SUPER_ADMIN");
        } else {
            authorities = userRepository.findAuthorityNames(user.getUserId());
        }
        if (authorities.stream().noneMatch(a -> a.startsWith("ROLE_"))) {
            log.warn("User has NO roles assigned: {}", username);
        }
        log.debug("Loaded {} authorities for {}", authorities.size(), username);

        return UserPrincipal.create(user, authorities);
    }

    @Transactional
    public UserDetails loadUserById(Integer userId) {
        AuthUser user = userRepository.findById(userId)
                .orElseThrow(() -> new UsernameNotFoundException("User not found with id: " + userId));

        return loadUserByUsername(user.getUsername());
    }
}
