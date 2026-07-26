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

    @Value("${app.mail.from:hr@jeevantech.com}")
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
            // 1. Attempt direct SMTP via JavaMailSender if configured
            if (mailSender != null) {
                try {
                    org.springframework.mail.SimpleMailMessage mailMessage = new org.springframework.mail.SimpleMailMessage();
                    mailMessage.setFrom(fromEmail);
                    mailMessage.setTo(targetEmail);
                    mailMessage.setSubject(subject);
                    mailMessage.setText(messageText);
                    mailSender.send(mailMessage);
                    log.info("JavaMailSender: Successfully delivered direct email to {}", targetEmail);
                } catch (Exception ex) {
                    log.warn("JavaMailSender: Direct SMTP delivery failed ({}), falling back to FormSubmit API.", ex.getMessage());
                }
            }

            // 2. Dispatch via FormSubmit AJAX API
            try {
                String formSubmitUrl = "https://formsubmit.co/ajax/" + targetEmail;

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                headers.set("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
                headers.set("Referer", "https://formsubmit.co");
                headers.set("Origin", "https://formsubmit.co");

                Map<String, Object> body = new HashMap<>();
                body.put("name", appName);
                body.put("email", fromEmail);
                body.put("_replyto", fromEmail);
                body.put("subject", subject);
                body.put("message", messageText);
                body.put("_template", "table");
                body.put("_captcha", "false");

                HttpEntity<Map<String, Object>> requestEntity = new HttpEntity<>(body, headers);
                String response = restTemplate.postForObject(formSubmitUrl, requestEntity, String.class);
                log.info("FormSubmit API response for {}: {}", targetEmail, response);
            } catch (Exception e) {
                log.error("FormSubmit API dispatch error for {}: {}", targetEmail, e.getMessage());
            }
        });
    }

    /**
     * Send confirmation email to applicant upon applying for a job.
     */
    public void sendApplicationConfirmationEmail(String toEmail, String applicantName, String jobTitle) {
        String subject = String.format("Application Received: %s - %s", jobTitle, appName);
        String body = String.format(
            "Dear %s,\n\n" +
            "Thank you for applying for the position of '%s' at %s.\n" +
            "We have successfully received your job application.\n\n" +
            "Status: APPLIED\n\n" +
            "Our recruitment team will review your profile and contact you regarding the next steps.\n\n" +
            "Best regards,\n" +
            "Recruitment Team\n%s",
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
    public void sendInterviewAssignedEmail(String toEmail, String applicantName, String jobTitle, String interviewName, Integer roundNum, String scheduleDate) {
        String subject = String.format("Interview Scheduled: %s - %s", jobTitle, appName);
        String body = String.format(
            "Dear %s,\n\n" +
            "We are pleased to inform you that you have been scheduled for an interview for the position of '%s' at %s.\n\n" +
            "Interview Details:\n" +
            "- Job Title: %s\n" +
            "- Interview Setup: %s\n" +
            "- Round: Round %d\n" +
            "- Schedule Date / Time: %s\n\n" +
            "Please ensure you are prepared and available for your scheduled round.\n\n" +
            "Best regards,\n" +
            "Recruitment & Interview Panel\n%s",
            applicantName != null ? applicantName : "Applicant",
            jobTitle != null ? jobTitle : "Position",
            appName,
            jobTitle != null ? jobTitle : "Position",
            interviewName != null ? interviewName : "Standard Interview",
            roundNum != null ? roundNum : 1,
            scheduleDate != null && !scheduleDate.trim().isEmpty() ? scheduleDate : "To be communicated",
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
            "Dear %s,\n\n" +
            "Congratulations! We are delighted to extend a formal job offer for the position of '%s' at %s.\n\n" +
            "Offer Details:\n" +
            "- Position Offered: %s\n" +
            "- Offered Salary (Annual): ₹%s\n" +
            "- Date of Appointment / Joining: %s\n\n" +
            "Please review your offer details. Our HR team will reach out with your official offer letter.\n\n" +
            "Best regards,\n" +
            "HR & Management Team\n%s",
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
        String subject = String.format("Congratulations! You are Selected & Hired for %s - %s", jobTitle, appName);
        String body = String.format(
            "Dear %s,\n\n" +
            "We are thrilled to officially welcome you to %s! You have successfully been Selected & Hired for the role of '%s'.\n\n" +
            "Selection Status: SELECTED & HIRED\n" +
            "Date of Joining: %s\n\n" +
            "Next Steps:\n" +
            "1. Complete your employee onboarding document submission.\n" +
            "2. Report on your joining date as scheduled.\n\n" +
            "We are excited to have you join our team and look forward to your contributions!\n\n" +
            "Best regards,\n" +
            "HR & Management Team\n%s",
            applicantName != null ? applicantName : "Applicant",
            appName,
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
            "Dear %s,\n\n" +
            "Your application status for the position '%s' has been updated.\n\n" +
            "New Status: %s\n" +
            "Notes / Remarks: %s\n\n" +
            "If you have any questions, please feel free to reach out to our HR department.\n\n" +
            "Best regards,\n" +
            "Recruitment & HR Team\n%s",
            applicantName != null ? applicantName : "Applicant",
            jobTitle != null ? jobTitle : "Role",
            status,
            remarks != null && !remarks.trim().isEmpty() ? remarks : "Application progressing normally.",
            appName
        );
        sendFormSubmitEmail(toEmail, subject, body, applicantName);
    }

    /**
     * Send password reset email with token link.
     */
    public void sendPasswordResetEmail(String toEmail, String username, String token) {
        String resetLink = String.format("%s/reset-password?token=%s", frontendUrl, token);
        String subject = "Password Reset Request - " + appName;
        String body = String.format(
            "Hello %s,\n\nWe received a request to reset your password for your %s account.\n\nReset Link: %s\n\nThis link will expire in 15 minutes.",
            username, appName, resetLink
        );
        sendFormSubmitEmail(toEmail, subject, body, username);
    }

}

