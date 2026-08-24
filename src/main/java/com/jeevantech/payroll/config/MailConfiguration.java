package com.jeevantech.payroll.config;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.util.Properties;

/**
 * Puts the SMTP transport into the encryption mode its port actually requires, and reports
 * the effective configuration at startup.
 *
 * <p>The two SMTP submission ports are not interchangeable. 587 expects a plaintext
 * connection that is upgraded in-band via STARTTLS; 465 expects TLS from the very first
 * byte (implicit SSL, "SMTPS"). Configuring one and connecting to the other does not
 * degrade gracefully — the handshake never completes and the send fails.
 *
 * <p>That is exactly what was happening: {@code application.yml} enabled STARTTLS
 * unconditionally while staging was pointed at port 465, so no login OTP had ever been
 * delivered. Deriving the mode from the port here, rather than leaving it as a second
 * independent setting someone must remember to change alongside the port, removes the
 * possibility of that pairing drifting again.
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
public class MailConfiguration {

    /** Port for implicit TLS. The whole session is encrypted; STARTTLS must not be used. */
    private static final int IMPLICIT_SSL_PORT = 465;

    /**
     * Shortest credential worth attempting. Provider app passwords are long — Zoho and
     * Google both issue 16 characters — so anything at this length is a truncated paste
     * rather than a real secret, and is worth saying so out loud at boot instead of
     * leaving it to look like an unexplained authentication failure much later.
     */
    private static final int SUSPICIOUSLY_SHORT_PASSWORD = 10;

    // Optional: mail is not configured at all in some environments, and the app must still
    // start. EmailService already tolerates a null sender.
    @Autowired(required = false)
    private JavaMailSenderImpl mailSender;

    @Value("${app.mail.from:}")
    private String configuredFrom;

    @PostConstruct
    void configureTransportSecurity() {
        if (mailSender == null) {
            log.warn("MAIL: no JavaMailSender configured — outbound email, including login OTP, "
                    + "is disabled in this environment.");
            return;
        }

        int port = mailSender.getPort();
        Properties props = mailSender.getJavaMailProperties();
        boolean implicitSsl = port == IMPLICIT_SSL_PORT;

        // Set both keys explicitly in both directions. Leaving the unused one absent would
        // let a stale value from application.yml or an env var survive and contradict this.
        props.put("mail.smtp.ssl.enable", String.valueOf(implicitSsl));
        props.put("mail.smtp.starttls.enable", String.valueOf(!implicitSsl));
        if (!implicitSsl) {
            // Fail rather than silently continue in the clear if the server does not offer
            // STARTTLS: credentials would otherwise cross the network unencrypted.
            props.put("mail.smtp.starttls.required", "true");
        } else {
            props.remove("mail.smtp.starttls.required");
        }

        // Reassign rather than rely on having mutated the map in place: JavaMailSenderImpl
        // builds its Session once and caches it, and this setter is what clears that cache.
        // Mutating the Properties alone would leave a Session created from the old values.
        mailSender.setJavaMailProperties(props);

        String password = mailSender.getPassword();
        int passwordLength = password == null ? 0 : password.length();
        String username = mailSender.getUsername();

        log.info("MAIL: host={} port={} mode={} username={} password={}",
                mailSender.getHost(), port,
                implicitSsl ? "implicit SSL" : "STARTTLS (required)",
                username == null || username.isBlank() ? "<not set>" : username,
                passwordLength == 0 ? "<not set>" : passwordLength + " chars");

        if (passwordLength == 0) {
            log.warn("MAIL: no SMTP password is set — every send will fail authentication.");
        } else if (passwordLength < SUSPICIOUSLY_SHORT_PASSWORD) {
            log.warn("MAIL: the SMTP password is only {} characters. Provider app passwords are "
                    + "typically 16, so this looks truncated. Authentication will fail until it "
                    + "is replaced with the full value.", passwordLength);
        }

        // A provider will not relay for a sender it does not own, so a From address on a
        // different domain to the authenticated account is rejected outright — an easy
        // misconfiguration to miss, because the failure looks like a delivery problem
        // rather than a configuration one.
        if (!configuredFrom.isBlank() && username != null && !username.isBlank()
                && !configuredFrom.equalsIgnoreCase(username)) {
            log.warn("MAIL: sending as '{}' while authenticated as '{}'. Most providers reject a "
                    + "From address they do not own; if sends fail with a sender/relay error, "
                    + "align APP_MAIL_FROM with SPRING_MAIL_USERNAME.", configuredFrom, username);
        }
    }
}
