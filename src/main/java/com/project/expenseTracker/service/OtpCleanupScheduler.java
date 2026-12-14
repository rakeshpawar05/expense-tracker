package com.project.expenseTracker.service;

import com.project.expenseTracker.repository.OtpTokenRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class OtpCleanupScheduler {

    private final OtpTokenRepository otpTokenRepository;

    /**
     * Purges expired or already-used OTP tokens older than 24 hours daily at 02:30 AM.
     */
    @Scheduled(cron = "0 30 2 * * *")
    @Transactional
    public void purgeExpiredOtpTokens() {
        int removed = otpTokenRepository.deleteExpiredOrUsedBefore(LocalDateTime.now().minusHours(24));
        if (removed > 0) {
            log.info("Purged {} stale OTP token(s)", removed);
        }
    }
}
