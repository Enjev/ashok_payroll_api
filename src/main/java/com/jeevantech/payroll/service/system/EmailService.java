package com.jeevantech.payroll.service.system;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Email service for sending emails via FormSubmit API (formsubmit.co)
 * and console logging previews.
 */
@Service
@Slf4j
public class EmailService {

    @Value("${app.frontend.url:http://localhost:3000}")
    private String frontendUrl;

    @Value("${app.name:JeevanTech Payroll System}")
    private String appName;

    // Resolved in application.yml, which falls back to the SMTP username. The old default
    // here was a hardcoded gmail.com address, which no non-Gmail provider will relay for.
    @Value("${app.mail.from:${spring.mail.username:}}")
    private String fromEmail;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.mail.javamail.JavaMailSender mailSender;

    private final RestTemplate restTemplate = new RestTemplate();

    /**
     * Sends an email via FormSubmit AJAX API / JavaMailSender to the specified recipient.
     */
    public void sendFormSubmitEmail(String recipientEmail, String subject, String messageText, String applicantName) {
        if (recipientEmail == null || recipientEmail.trim().isEmpty()) {
            log.warn("EmailService: Skipping email dispatch because recipient address is empty.");
            return;
        }

        String targetEmail = recipientEmail.trim();

        log.info("=".repeat(80));
        log.info("EMAIL DISPATCH PROCESS");
        log.info("From: {} ({})", appName, fromEmail);
        log.info("To: {}", targetEmail);
        log.info("Applicant: {}", applicantName);
        log.info("Subject: {}", subject);
        log.info("Message Body:\n{}", messageText);
        log.info("=".repeat(80));

        CompletableFuture.runAsync(() -> {
            if (mailSender == null) {
                log.warn("JavaMailSender is NOT configured! Unable to send email.");
                return;
            }
            if (fromEmail == null || fromEmail.isBlank()) {
                // Otherwise this surfaces as an opaque AddressException from JavaMail rather
                // than pointing at the two settings that are actually missing.
                log.error("No sender address configured — set SPRING_MAIL_USERNAME (or "
                        + "APP_MAIL_FROM). Cannot send '{}' to {}.", subject, targetEmail);
                return;
            }
            try {
                jakarta.mail.internet.MimeMessage mimeMessage = mailSender.createMimeMessage();
                org.springframework.mail.javamail.MimeMessageHelper helper = new org.springframework.mail.javamail.MimeMessageHelper(mimeMessage, true, "UTF-8");
                helper.setFrom(fromEmail);
                helper.setTo(targetEmail);
                helper.setSubject(subject);
                helper.setText(messageText, true);
                mailSender.send(mimeMessage);
                log.info("Successfully delivered direct HTML email to {}", targetEmail);
            } catch (Exception ex) {
                log.error("Failed to send SMTP email to {}: {}", targetEmail, ex.getMessage());
            }
        });
    }

    /**
     * Send confirmation email to applicant upon applying for a job.
     */
    public void sendApplicationConfirmationEmail(String toEmail, String applicantName, String jobTitle) {
        String subject = String.format("Application Received: %s - %s", jobTitle, appName);
        String body = String.format(
            "<html><body style='font-family: Arial, sans-serif; color: #333;'>" +
            "<div style='max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #ddd; border-radius: 5px;'>" +
            "<h2 style='color: #0056b3;'>Application Received</h2>" +
            "<p>Dear <strong>%s</strong>,</p>" +
            "<p>Thank you for applying for the position of <strong>'%s'</strong> at %s.</p>" +
            "<p>We have successfully received your job application.</p>" +
            "<p style='background-color: #f8f9fa; padding: 10px; border-left: 4px solid #0056b3;'>" +
            "<strong>Status:</strong> APPLIED</p>" +
            "<p>Our recruitment team will review your profile and contact you regarding the next steps.</p>" +
            "<br/><p>Best regards,<br/><strong>Recruitment Team</strong><br/>%s</p>" +
            "</div></body></html>",
            applicantName != null ? applicantName : "Applicant",
            jobTitle != null ? jobTitle : "Role",
            appName,
            appName
        );
        sendFormSubmitEmail(toEmail, subject, body, applicantName);
    }

    /**
     * Send Interview Assignment email notification when candidate is assigned to an interview round.
     */
    public void sendInterviewAssignedEmail(String toEmail, String applicantName, String jobTitle, String interviewName, Integer roundNum, String scheduleInfo) {
        String subject = String.format("Interview Scheduled: %s - %s", jobTitle, appName);
        String body = String.format(
            "<html><body style='font-family: Arial, sans-serif; color: #333;'>" +
            "<div style='max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #ddd; border-radius: 5px;'>" +
            "<h2 style='color: #0056b3;'>Interview Scheduled</h2>" +
            "<p>Dear <strong>%s</strong>,</p>" +
            "<p>We are pleased to inform you that you have been scheduled for an interview for the position of <strong>'%s'</strong> at %s.</p>" +
            "<table style='width: 100%%; border-collapse: collapse; margin-top: 15px; margin-bottom: 15px;'>" +
            "<tr><td style='padding: 8px; border: 1px solid #ddd;'><strong>Job Title</strong></td><td style='padding: 8px; border: 1px solid #ddd;'>%s</td></tr>" +
            "<tr><td style='padding: 8px; border: 1px solid #ddd;'><strong>Interview Setup</strong></td><td style='padding: 8px; border: 1px solid #ddd;'>%s</td></tr>" +
            "<tr><td style='padding: 8px; border: 1px solid #ddd;'><strong>Round</strong></td><td style='padding: 8px; border: 1px solid #ddd;'>Round %d</td></tr>" +
            "<tr><td style='padding: 8px; border: 1px solid #ddd;'><strong>Schedule</strong></td><td style='padding: 8px; border: 1px solid #ddd;'>%s</td></tr>" +
            "</table>" +
            "<p>Please ensure you are prepared and available for your scheduled round.</p>" +
            "<br/><p>Best regards,<br/><strong>Recruitment & Interview Panel</strong><br/>%s</p>" +
            "</div></body></html>",
            applicantName != null ? applicantName : "Applicant",
            jobTitle != null ? jobTitle : "Position",
            appName,
            jobTitle != null ? jobTitle : "Position",
            interviewName != null ? interviewName : "Standard Interview",
            roundNum != null ? roundNum : 1,
            scheduleInfo != null && !scheduleInfo.trim().isEmpty() ? scheduleInfo : "To be communicated",
            appName
        );
        sendFormSubmitEmail(toEmail, subject, body, applicantName);
    }

    /**
     * Send Interview Completed email notification.
     */
    public void sendInterviewCompletedEmail(String toEmail, String applicantName, String jobTitle) {
        String subject = String.format("Interview Process Completed: %s - %s", jobTitle, appName);
        String body = String.format(
            "<html><body style='font-family: Arial, sans-serif; color: #333;'>" +
            "<div style='max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #ddd; border-radius: 5px;'>" +
            "<h2 style='color: #0056b3;'>Interview Process Completed</h2>" +
            "<p>Dear <strong>%s</strong>,</p>" +
            "<p>You have successfully completed all rounds of your interview for the position of <strong>'%s'</strong> at %s.</p>" +
            "<p>Our team is currently reviewing all candidates.</p>" +
            "<p style='background-color: #e9ecef; padding: 10px; border-left: 4px solid #6c757d;'>" +
            "We will be in touch with our decision.</p>" +
            "<br/><p>Best regards,<br/><strong>Recruitment Team</strong><br/>%s</p>" +
            "</div></body></html>",
            applicantName != null ? applicantName : "Applicant",
            jobTitle != null ? jobTitle : "Role",
            appName,
            appName
        );
        sendFormSubmitEmail(toEmail, subject, body, applicantName);
    }

    /**
     * Send Job Offer email notification with salary & appointment details.
     */
    public void sendJobOfferEmail(String toEmail, String applicantName, String jobTitle, String salary, String joiningDate) {
        String subject = String.format("Job Offer Extended: %s - %s", jobTitle, appName);
        String body = String.format(
            "<html><body style='font-family: Arial, sans-serif; color: #333;'>" +
            "<div style='max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #ddd; border-radius: 5px;'>" +
            "<h2 style='color: #28a745;'>Job Offer Extended</h2>" +
            "<p>Dear <strong>%s</strong>,</p>" +
            "<p>Congratulations! We are delighted to extend a formal job offer for the position of <strong>'%s'</strong> at %s.</p>" +
            "<table style='width: 100%%; border-collapse: collapse; margin-top: 15px; margin-bottom: 15px;'>" +
            "<tr><td style='padding: 8px; border: 1px solid #ddd;'><strong>Position Offered</strong></td><td style='padding: 8px; border: 1px solid #ddd;'>%s</td></tr>" +
            "<tr><td style='padding: 8px; border: 1px solid #ddd;'><strong>Offered Salary</strong></td><td style='padding: 8px; border: 1px solid #ddd;'>%s</td></tr>" +
            "<tr><td style='padding: 8px; border: 1px solid #ddd;'><strong>Date of Joining</strong></td><td style='padding: 8px; border: 1px solid #ddd;'>%s</td></tr>" +
            "</table>" +
            "<p>Please review your offer details. Our HR team will reach out with your official offer letter.</p>" +
            "<br/><p>Best regards,<br/><strong>HR & Management Team</strong><br/>%s</p>" +
            "</div></body></html>",
            applicantName != null ? applicantName : "Applicant",
            jobTitle != null ? jobTitle : "Position",
            appName,
            jobTitle != null ? jobTitle : "Position",
            salary != null ? salary : "As per norms",
            joiningDate != null && !joiningDate.trim().isEmpty() ? joiningDate : "To be finalized",
            appName
        );
        sendFormSubmitEmail(toEmail, subject, body, applicantName);
    }

    /**
     * Send Selection & Hired email notification when applicant is officially hired/selected.
     */
    public void sendHiredSelectedEmail(String toEmail, String applicantName, String jobTitle, String joiningDate) {
        String subject = String.format("Congratulations! You are Selected for %s - %s", jobTitle, appName);
        String body = String.format(
            "<html><body style='font-family: Arial, sans-serif; color: #333;'>" +
            "<div style='max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #ddd; border-radius: 5px;'>" +
            "<h2 style='color: #28a745;'>Welcome to %s!</h2>" +
            "<p>Dear <strong>%s</strong>,</p>" +
            "<p>We are thrilled to officially welcome you! You have successfully been Selected & Hired for the role of <strong>'%s'</strong>.</p>" +
            "<p style='background-color: #d4edda; color: #155724; padding: 10px; border-left: 4px solid #28a745;'>" +
            "<strong>Selection Status:</strong> SELECTED & HIRED<br/>" +
            "<strong>Date of Joining:</strong> %s</p>" +
            "<h3>Next Steps:</h3>" +
            "<ol>" +
            "<li>Complete your employee onboarding document submission.</li>" +
            "<li>Report on your joining date as scheduled.</li>" +
            "</ol>" +
            "<p>We are excited to have you join our team and look forward to your contributions!</p>" +
            "<br/><p>Best regards,<br/><strong>HR & Management Team</strong><br/>%s</p>" +
            "</div></body></html>",
            appName,
            applicantName != null ? applicantName : "Applicant",
            jobTitle != null ? jobTitle : "Position",
            joiningDate != null && !joiningDate.trim().isEmpty() ? joiningDate : "To be finalized",
            appName
        );
        sendFormSubmitEmail(toEmail, subject, body, applicantName);
    }

    /**
     * Send general status update email to applicant when HR updates application status.
     */
    public void sendApplicantStatusUpdateEmail(String toEmail, String applicantName, String jobTitle, String status, String remarks) {
        String subject = String.format("Application Status Update: %s (%s)", jobTitle, status);
        String body = String.format(
            "<html><body style='font-family: Arial, sans-serif; color: #333;'>" +
            "<div style='max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #ddd; border-radius: 5px;'>" +
            "<h2 style='color: #17a2b8;'>Application Status Update</h2>" +
            "<p>Dear <strong>%s</strong>,</p>" +
            "<p>Your application status for the position <strong>'%s'</strong> has been updated.</p>" +
            "<p style='background-color: #e9ecef; padding: 10px; border-left: 4px solid #17a2b8;'>" +
            "<strong>New Status:</strong> %s<br/>" +
            "<strong>Notes / Remarks:</strong> %s</p>" +
            "<p>If you have any questions, please feel free to reach out to our HR department.</p>" +
            "<br/><p>Best regards,<br/><strong>Recruitment & HR Team</strong><br/>%s</p>" +
            "</div></body></html>",
            applicantName != null ? applicantName : "Applicant",
            jobTitle != null ? jobTitle : "Role",
            status,
            remarks != null && !remarks.trim().isEmpty() ? remarks : "Application progressing normally.",
            appName
        );
        sendFormSubmitEmail(toEmail, subject, body, applicantName);
    }

    /**
     * Send password reset email with secure token link.
     */
    public void sendPasswordResetEmail(String toEmail, String username, String token) {
        String resetLink = String.format("%s/reset-password?token=%s", frontendUrl, token);
        String subject = String.format("%s - Password Reset Request", appName);
        String body = String.format(
            "<!DOCTYPE html>" +
            "<html>" +
            "<head>" +
            "<meta charset='utf-8'>" +
            "<meta name='viewport' content='width=device-width, initial-scale=1.0'>" +
            "</head>" +
            "<body style='margin:0; padding:0; background-color:#f4f6f8; font-family: -apple-system, BlinkMacSystemFont, \"Segoe UI\", Roboto, Helvetica, Arial, sans-serif; color:#1e293b;'>" +
            "<table width='100%%' border='0' cellspacing='0' cellpadding='0' style='background-color:#f4f6f8; padding:30px 15px;'>" +
            "<tr><td align='center'>" +
            "<table width='100%%' border='0' cellspacing='0' cellpadding='0' style='max-width:520px; background-color:#ffffff; border-radius:12px; overflow:hidden; box-shadow:0 4px 16px rgba(0,0,0,0.06); border:1px solid #e2e8f0;'>" +
            "<!-- Header -->" +
            "<tr><td style='background:linear-gradient(135deg, #0891b2 0%%, #0e7490 100%%); padding:28px 32px; text-align:center;'>" +
            "<h1 style='margin:0; color:#ffffff; font-size:22px; font-weight:700; letter-spacing:-0.5px;'>%s</h1>" +
            "<p style='margin:6px 0 0 0; color:rgba(255,255,255,0.85); font-size:13px;'>Password Reset Request</p>" +
            "</td></tr>" +
            "<!-- Body -->" +
            "<tr><td style='padding:32px 32px 24px 32px;'>" +
            "<p style='margin:0 0 16px 0; font-size:15px; line-height:1.5; color:#334155;'>Hello <strong>%s</strong>,</p>" +
            "<p style='margin:0 0 24px 0; font-size:14px; line-height:1.6; color:#475569;'>We received a request to reset your password. Click the button below to create a new password for your account:</p>" +
            "<!-- Button -->" +
            "<div style='text-align:center; margin:28px 0;'>" +
            "<a href='%s' target='_blank' style='display:inline-block; background-color:#0891b2; color:#ffffff; font-size:14.5px; font-weight:600; text-decoration:none; padding:14px 32px; border-radius:8px; box-shadow:0 2px 6px rgba(8,145,178,0.3);'>Reset Password</a>" +
            "</div>" +
            "<p style='margin:0 0 10px 0; font-size:12.5px; color:#64748b;'>If the button doesn't work, copy and paste this URL into your browser:</p>" +
            "<p style='margin:0 0 20px 0; font-size:11.5px; color:#0e7490; word-break:break-all; background-color:#f8fafc; padding:10px 14px; border-radius:6px; border:1px solid #e2e8f0;'><a href='%s' style='color:#0891b2; text-decoration:none;'>%s</a></p>" +
            "<!-- Security Notice -->" +
            "<div style='background-color:#fffbeb; border-left:4px solid #f59e0b; padding:12px 16px; border-radius:6px; margin:24px 0;'>" +
            "<p style='margin:0; font-size:12.5px; line-height:1.5; color:#92400e;'>" +
            "<strong>Note:</strong> This link is valid for <strong>15 minutes</strong>. If you did not request a password reset, you can safely ignore this email — your password will remain unchanged." +
            "</p>" +
            "</div>" +
            "<p style='margin:24px 0 0 0; font-size:13px; color:#64748b; line-height:1.5;'>" +
            "Best regards,<br/>" +
            "<strong style='color:#334155;'>%s Support Team</strong>" +
            "</p>" +
            "</td></tr>" +
            "<!-- Footer -->" +
            "<tr><td style='background-color:#f8fafc; padding:16px 32px; text-align:center; border-top:1px solid #f1f5f9;'>" +
            "<p style='margin:0; font-size:11.5px; color:#94a3b8;'>This is an automated security notification. Please do not reply directly to this email.</p>" +
            "</td></tr>" +
            "</table>" +
            "</td></tr></table>" +
            "</body></html>",
            appName,
            username != null ? username : "User",
            resetLink,
            resetLink,
            resetLink,
            appName
        );
        sendFormSubmitEmail(toEmail, subject, body, username);
    }

    /**
     * Send professional two-factor authentication (2FA) login OTP email.
     */
    public void sendLoginOtpEmail(String toEmail, String username, String otpCode, int expiryMinutes) {
        String subject = String.format("%s - Login Verification Code", appName);
        String body = String.format(
            "<!DOCTYPE html>" +
            "<html>" +
            "<head>" +
            "<meta charset='utf-8'>" +
            "<meta name='viewport' content='width=device-width, initial-scale=1.0'>" +
            "</head>" +
            "<body style='margin:0; padding:0; background-color:#f4f6f8; font-family: -apple-system, BlinkMacSystemFont, \"Segoe UI\", Roboto, Helvetica, Arial, sans-serif; color:#1e293b;'>" +
            "<table width='100%%' border='0' cellspacing='0' cellpadding='0' style='background-color:#f4f6f8; padding:30px 15px;'>" +
            "<tr><td align='center'>" +
            "<table width='100%%' border='0' cellspacing='0' cellpadding='0' style='max-width:520px; background-color:#ffffff; border-radius:12px; overflow:hidden; box-shadow:0 4px 16px rgba(0,0,0,0.06); border:1px solid #e2e8f0;'>" +
            "<!-- Header -->" +
            "<tr><td style='background:linear-gradient(135deg, #0891b2 0%%, #0e7490 100%%); padding:28px 32px; text-align:center;'>" +
            "<h1 style='margin:0; color:#ffffff; font-size:22px; font-weight:700; letter-spacing:-0.5px;'>%s</h1>" +
            "<p style='margin:6px 0 0 0; color:rgba(255,255,255,0.85); font-size:13px;'>Two-Factor Authentication Security Code</p>" +
            "</td></tr>" +
            "<!-- Body -->" +
            "<tr><td style='padding:32px 32px 24px 32px;'>" +
            "<p style='margin:0 0 16px 0; font-size:15px; line-height:1.5; color:#334155;'>Hello <strong>%s</strong>,</p>" +
            "<p style='margin:0 0 24px 0; font-size:14px; line-height:1.6; color:#475569;'>A request has been made to access your account. Please use the verification code below to complete your login:</p>" +
            "<!-- OTP Box -->" +
            "<div style='text-align:center; margin:28px 0;'>" +
            "<div style='display:inline-block; background-color:#f0fdfa; border:2px dashed #0d9488; border-radius:10px; padding:16px 36px;'>" +
            "<span style='font-size:32px; font-weight:800; letter-spacing:10px; color:#0f766e; font-family: Monaco, Menlo, Consolas, monospace; display:block; padding-left:10px;'>%s</span>" +
            "</div>" +
            "<p style='margin:10px 0 0 0; font-size:12.5px; color:#64748b;'>This code is valid for <strong>%d minutes</strong>.</p>" +
            "</div>" +
            "<!-- Security Notice -->" +
            "<div style='background-color:#fffbeb; border-left:4px solid #f59e0b; padding:12px 16px; border-radius:6px; margin:24px 0;'>" +
            "<p style='margin:0; font-size:12.5px; line-height:1.5; color:#92400e;'>" +
            "<strong>Security Note:</strong> Do not share this code with anyone. If you did not initiate this sign-in attempt, please contact your system administrator immediately." +
            "</p>" +
            "</div>" +
            "<p style='margin:24px 0 0 0; font-size:13px; color:#64748b; line-height:1.5;'>" +
            "Best regards,<br/>" +
            "<strong style='color:#334155;'>%s Security Team</strong>" +
            "</p>" +
            "</td></tr>" +
            "<!-- Footer -->" +
            "<tr><td style='background-color:#f8fafc; padding:16px 32px; text-align:center; border-top:1px solid #f1f5f9;'>" +
            "<p style='margin:0; font-size:11.5px; color:#94a3b8;'>This is an automated security notification. Please do not reply directly to this email.</p>" +
            "</td></tr>" +
            "</table>" +
            "</td></tr></table>" +
            "</body></html>",
            appName,
            username != null ? username : "User",
            otpCode,
            expiryMinutes,
            appName
        );
        sendFormSubmitEmail(toEmail, subject, body, username);
    }
}

