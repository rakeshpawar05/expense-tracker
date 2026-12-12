package com.project.expenseTracker.service;

import com.project.expenseTracker.entity.OtpToken;
import com.project.expenseTracker.entity.User;
import com.project.expenseTracker.enums.OtpPurpose;
import com.project.expenseTracker.exception.InvalidRequestException;
import com.project.expenseTracker.repository.OtpTokenRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class OtpService {

    private static final int OTP_EXPIRY_MINUTES = 10;
    private static final int MAX_ATTEMPTS = 5;
    private static final int RESEND_COOLDOWN_SECONDS = 30;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final OtpTokenRepository otpTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;

    @Transactional
    public void sendOtp(String email, String recipientName, User user, OtpPurpose purpose) {
        String normalizedEmail = email.trim().toLowerCase();
        LocalDateTime now = LocalDateTime.now();

        Optional<OtpToken> latestOpt = otpTokenRepository
                .findTopByEmailIgnoreCaseAndPurposeAndUsedFalseOrderByCreatedAtDesc(normalizedEmail, purpose);
        if (latestOpt.isPresent() && latestOpt.get().getCreatedAt().isAfter(now.minusSeconds(RESEND_COOLDOWN_SECONDS))) {
            throw new InvalidRequestException("Please wait 30 seconds before requesting another OTP.");
        }

        otpTokenRepository.invalidateActiveTokens(normalizedEmail, purpose);

        String otp = String.format("%06d", RANDOM.nextInt(1_000_000));
        OtpToken token = OtpToken.builder()
                .email(normalizedEmail)
                .otpHash(passwordEncoder.encode(otp))
                .purpose(purpose)
                .user(user)
                .expiresAt(now.plusMinutes(OTP_EXPIRY_MINUTES))
                .attempts(0)
                .used(false)
                .createdAt(now)
                .build();
        otpTokenRepository.save(token);

        emailService.sendOtpEmail(normalizedEmail, recipientName, otp, purpose);
    }

    @Transactional
    public OtpToken verifyOtp(String email, String otp, OtpPurpose purpose) {
        String normalizedEmail = email.trim().toLowerCase();
        String trimmedOtp = otp != null ? otp.trim() : "";
        LocalDateTime now = LocalDateTime.now();

        OtpToken token = otpTokenRepository
                .findTopByEmailIgnoreCaseAndPurposeAndUsedFalseOrderByCreatedAtDesc(normalizedEmail, purpose)
                .orElseThrow(() -> new InvalidRequestException("No active OTP found. Please request a new code."));

        if (token.getExpiresAt().isBefore(now)) {
            token.setUsed(true);
            otpTokenRepository.save(token);
            throw new InvalidRequestException("OTP has expired. Please request a new code.");
        }

        if (token.getAttempts() >= MAX_ATTEMPTS) {
            token.setUsed(true);
            otpTokenRepository.save(token);
            throw new InvalidRequestException("Too many invalid OTP attempts. Please request a new code.");
        }

        if (!passwordEncoder.matches(trimmedOtp, token.getOtpHash())) {
            int nextAttempts = token.getAttempts() + 1;
            token.setAttempts(nextAttempts);
            if (nextAttempts >= MAX_ATTEMPTS) {
                token.setUsed(true);
            }
            otpTokenRepository.save(token);
            throw new InvalidRequestException("Invalid OTP code. Please try again.");
        }

        token.setUsed(true);
        return otpTokenRepository.save(token);
    }
}
