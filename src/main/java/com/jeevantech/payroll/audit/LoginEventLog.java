package com.jeevantech.payroll.audit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Sign-in activity in the change log. These are events, not row changes, so no trigger sees them. */
@Slf4j
@Component
@RequiredArgsConstructor
public class LoginEventLog {

    private final JdbcTemplate jdbc;

    public void loggedIn(String username) {
        write("LOGIN", username);
    }

    public void loggedOut(String username) {
        write("LOGOUT", username);
    }

    /** Called after the failed attempt's transaction is gone; must not replace the real error. */
    public void loginFailed(String username) {
        try {
            write("LOGIN_FAILED", username);
        } catch (RuntimeException ex) {
            log.error("Could not record the failed login", ex);
        }
    }

    private void write(String action, String username) {
        jdbc.query("SELECT sys_write_change(?, NULL, NULL, NULL, NULL, ?)", rs -> { }, action, username);
    }
}
