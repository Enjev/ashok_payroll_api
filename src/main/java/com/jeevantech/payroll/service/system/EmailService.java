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

    @Value("${app.mail.from:hrjeevantechtest@gmail.com}")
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
     * Send password reset email with token link.
     */
    public void sendPasswordResetEmail(String toEmail, String username, String token) {
        String resetLink = String.format("%s/reset-password?token=%s", frontendUrl, token);
        String subject = "Password Reset Request - " + appName;
        String body = String.format(
            "<html><body style='font-family: Arial, sans-serif; color: #333;'>" +
            "<div style='max-width: 600px; margin: 0 auto; padding: 20px; border: 1px solid #ddd; border-radius: 5px;'>" +
            "<h2 style='color: #dc3545;'>Password Reset Request</h2>" +
            "<p>Hello <strong>%s</strong>,</p>" +
            "<p>We received a request to reset your password for your %s account.</p>" +
            "<p><a href='%s' style='display: inline-block; padding: 10px 20px; background-color: #007bff; color: white; text-decoration: none; border-radius: 5px;'>Reset Password</a></p>" +
            "<p>If the button doesn't work, copy and paste this link into your browser:<br/><a href='%s'>%s</a></p>" +
            "<p style='color: #dc3545; font-size: 0.9em;'>This link will expire in 15 minutes.</p>" +
            "<br/><p>Best regards,<br/><strong>%s Support Team</strong></p>" +
            "</div></body></html>",
            username, appName, resetLink, resetLink, resetLink, appName
        );
        sendFormSubmitEmail(toEmail, subject, body, username);
    }


}

