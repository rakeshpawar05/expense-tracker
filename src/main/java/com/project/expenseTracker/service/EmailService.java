package com.project.expenseTracker.service;

import com.project.expenseTracker.enums.OtpPurpose;
import com.project.expenseTracker.exception.InvalidRequestException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class EmailService {

    @Value("${brevo.api.key:}")
    private String brevoApiKey;

    @Value("${brevo.api.url:https://api.brevo.com/v3/smtp/email}")
    private String brevoApiUrl;

    @Value("${brevo.sender.email:}")
    private String senderEmail;

    @Value("${brevo.sender.name:ExpenseFlow}")
    private String senderName;

    private final RestTemplate restTemplate;

    public EmailService() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10000);
        factory.setReadTimeout(10000);
        this.restTemplate = new RestTemplate(factory);
    }

    public void sendOtpEmail(String toEmail, String recipientName, String otp, OtpPurpose purpose) {
        if (brevoApiKey == null || brevoApiKey.isBlank() || senderEmail == null || senderEmail.isBlank()) {
            log.error("Brevo email service is not configured (BREVO_API_KEY or BREVO_SENDER_EMAIL missing)");
            throw new InvalidRequestException("Email delivery service is not configured on the server.");
        }

        String subject = switch (purpose) {
            case REGISTER_VERIFY -> "Verify your ExpenseFlow account";
            case EMAIL_VERIFY -> "Verify your ExpenseFlow email address";
            case EMAIL_CHANGE -> "Confirm your new ExpenseFlow email address";
            case PASSWORD_RESET -> "Reset your ExpenseFlow password";
        };

        String actionDescription = switch (purpose) {
            case REGISTER_VERIFY -> "Use the verification code below to activate your new ExpenseFlow account.";
            case EMAIL_VERIFY -> "Use the verification code below to verify your email address.";
            case EMAIL_CHANGE -> "Use the verification code below to confirm updating your ExpenseFlow email address.";
            case PASSWORD_RESET -> "Use the code below to reset your ExpenseFlow password. If you didn't request this, you can safely ignore this email.";
        };

        String safeName = (recipientName != null && !recipientName.isBlank()) ? escapeHtml(recipientName) : "there";
        String htmlContent = """
                <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; background:#090d16; color:#e2e8f0; padding:32px 16px;">
                  <div style="max-width:480px; margin:0 auto; background:#0f172a; border:1px solid #1e293b; border-radius:16px; padding:28px;">
                    <div style="display:flex; align-items:center; gap:10px; margin-bottom:20px;">
                      <span style="display:inline-block; width:34px; height:34px; line-height:34px; text-align:center; border-radius:10px; background:#4f46e5; color:#ffffff; font-weight:700; font-size:18px;">₹</span>
                      <span style="font-size:16px; font-weight:700; color:#ffffff; margin-left:8px;">ExpenseFlow</span>
                    </div>
                    <p style="font-size:14px; color:#cbd5e1; margin:0 0 12px;">Hi %s,</p>
                    <p style="font-size:13px; color:#94a3b8; line-height:1.6; margin:0 0 22px;">%s</p>
                    <div style="background:#020617; border:1px solid #334155; border-radius:12px; padding:18px; text-align:center; margin-bottom:20px;">
                      <span style="font-family:monospace; font-size:30px; font-weight:800; letter-spacing:8px; color:#818cf8;">%s</span>
                    </div>
                    <p style="font-size:12px; color:#64748b; margin:0;">This code expires in <strong>10 minutes</strong> and can only be used once.</p>
                  </div>
                </div>
                """.formatted(safeName, actionDescription, otp);

        if (!sendHtmlEmail(toEmail, recipientName, subject, htmlContent, true)) {
            throw new InvalidRequestException("Unable to send email right now. Please try again shortly.");
        }
    }

    public boolean sendBudgetAlertEmail(
            String toEmail,
            String recipientName,
            String categoryName,
            String monthLabel,
            int spentAmount,
            int budgetAmount,
            int thresholdPct) {
        if (brevoApiKey == null || brevoApiKey.isBlank() || senderEmail == null || senderEmail.isBlank()) {
            return false;
        }
        String safeName = (recipientName != null && !recipientName.isBlank()) ? escapeHtml(recipientName) : "there";
        String safeCategory = escapeHtml(categoryName);
        String badgeColor = thresholdPct >= 100 ? "#f43f5e" : "#f59e0b";
        String headline = thresholdPct >= 100
                ? "Budget Limit Exceeded for " + categoryName
                : "80% Budget Warning for " + categoryName;
        String htmlContent = """
                <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; background:#090d16; color:#e2e8f0; padding:32px 16px;">
                  <div style="max-width:480px; margin:0 auto; background:#0f172a; border:1px solid #1e293b; border-radius:16px; padding:28px;">
                    <span style="display:inline-block; padding:4px 10px; border-radius:999px; background:%s; color:#fff; font-size:11px; font-weight:700; margin-bottom:14px;">%d%% THRESHOLD REACHED</span>
                    <p style="font-size:14px; color:#cbd5e1; margin:0 0 10px;">Hi %s,</p>
                    <p style="font-size:13px; color:#94a3b8; line-height:1.6; margin:0 0 18px;">
                      Your <strong>%s</strong> spending in <strong>%s</strong> has reached <strong>₹%,d</strong> of your <strong>₹%,d</strong> monthly budget.
                    </p>
                    <p style="font-size:12px; color:#64748b; margin:0;">You can adjust category budgets or alert preferences anytime in ExpenseFlow.</p>
                  </div>
                </div>
                """.formatted(badgeColor, thresholdPct, safeName, safeCategory, escapeHtml(monthLabel), spentAmount, budgetAmount);
        return sendHtmlEmail(toEmail, recipientName, headline, htmlContent, false);
    }

    public boolean sendSubscriptionReminderEmail(
            String toEmail,
            String recipientName,
            String subscriptionName,
            int amount,
            String dueDate,
            String paymentMethod) {
        if (brevoApiKey == null || brevoApiKey.isBlank() || senderEmail == null || senderEmail.isBlank()) {
            return false;
        }
        String safeName = (recipientName != null && !recipientName.isBlank()) ? escapeHtml(recipientName) : "there";
        String safeSub = escapeHtml(subscriptionName);
        String safeMethod = paymentMethod != null && !paymentMethod.isBlank() ? escapeHtml(paymentMethod) : "AutoPay";
        String subject = "Upcoming Renewal: " + subscriptionName + " (₹" + amount + " on " + dueDate + ")";
        String htmlContent = """
                <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; background:#090d16; color:#e2e8f0; padding:32px 16px;">
                  <div style="max-width:480px; margin:0 auto; background:#0f172a; border:1px solid #1e293b; border-radius:16px; padding:28px;">
                    <span style="display:inline-block; padding:4px 10px; border-radius:999px; background:#6366f1; color:#fff; font-size:11px; font-weight:700; margin-bottom:14px;">RENEWAL REMINDER</span>
                    <p style="font-size:14px; color:#cbd5e1; margin:0 0 10px;">Hi %s,</p>
                    <p style="font-size:13px; color:#94a3b8; line-height:1.6; margin:0 0 16px;">
                      Your recurring bill <strong>%s</strong> for <strong>₹%,d</strong> (%s) is scheduled for <strong>%s</strong>.
                    </p>
                    <p style="font-size:12px; color:#64748b; margin:0;">Manage renewal reminders and auto-logging on the Subscriptions page in ExpenseFlow.</p>
                  </div>
                </div>
                """.formatted(safeName, safeSub, amount, safeMethod, escapeHtml(dueDate));
        return sendHtmlEmail(toEmail, recipientName, subject, htmlContent, false);
    }

    private boolean sendHtmlEmail(
            String toEmail,
            String recipientName,
            String subject,
            String htmlContent,
            boolean throwOnFailure) {
        Map<String, Object> payload = Map.of(
                "sender", Map.of("name", senderName, "email", senderEmail),
                "to", List.of(Map.of("email", toEmail, "name", recipientName != null ? recipientName : toEmail)),
                "subject", subject,
                "htmlContent", htmlContent
        );

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        headers.set("api-key", brevoApiKey);

        try {
            ResponseEntity<String> response = restTemplate.postForEntity(
                    brevoApiUrl,
                    new HttpEntity<>(payload, headers),
                    String.class
            );
            if (!response.getStatusCode().is2xxSuccessful()) {
                log.error("Brevo API returned non-2xx status {} for {}", response.getStatusCode(), toEmail);
                if (throwOnFailure) {
                    throw new InvalidRequestException("Failed to send verification email. Please try again.");
                }
                return false;
            }
            return true;
        } catch (InvalidRequestException ex) {
            if (throwOnFailure) throw ex;
            return false;
        } catch (Exception ex) {
            log.error("Error calling Brevo API for {}", toEmail, ex);
            if (throwOnFailure) {
                throw new InvalidRequestException("Unable to send email right now. Please try again shortly.");
            }
            return false;
        }
    }

    private String escapeHtml(String input) {
        return input
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
