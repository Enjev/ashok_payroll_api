package com.jeevantech.payroll.service.auth;

import com.jeevantech.payroll.dto.request.auth.CreateSupportAccountRequest;
import com.jeevantech.payroll.entity.auth.SupportLevel;
import com.jeevantech.payroll.entity.auth.UserType;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Creates the first full support account from server settings, so that no password is ever kept in
 * the code or a migration. Does nothing once an active full support account exists; the settings
 * can then be removed. A bad value is logged and never stops the application from starting.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SupportAccountBootstrap implements ApplicationRunner {

    private final AuthUserRepository userRepository;
    private final SupportAccountService supportAccountService;

    @Value("${app.support.bootstrap.username:}")
    private String username;
    @Value("${app.support.bootstrap.password:}")
    private String password;
    @Value("${app.support.bootstrap.email:}")
    private String email;
    @Value("${app.support.bootstrap.full-name:}")
    private String fullName;

    @Override
    public void run(ApplicationArguments args) {
        if (username.isBlank() && password.isBlank()) {
            return;
        }
        if (username.isBlank() || password.isBlank() || email.isBlank() || fullName.isBlank()) {
            log.error("Support account not created: set all of APP_SUPPORT_BOOTSTRAP_USERNAME, "
                    + "_PASSWORD, _EMAIL and _FULL_NAME");
            return;
        }
        if (userRepository.existsByUserTypeAndSupportLevelAndIsActiveTrue(UserType.SUPPORT, SupportLevel.FULL)) {
            return;
        }
        try {
            CreateSupportAccountRequest request = new CreateSupportAccountRequest();
            request.setUsername(username);
            request.setPassword(password);
            request.setEmail(email);
            request.setFullName(fullName);
            request.setSupportLevel(SupportLevel.FULL);
            supportAccountService.create(request);
        } catch (RuntimeException ex) {
            log.error("Support account '{}' not created: {}", username, ex.getMessage());
        }
    }
}
