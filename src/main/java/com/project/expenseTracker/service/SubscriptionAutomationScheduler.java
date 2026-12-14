package com.project.expenseTracker.service;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

@Component
@RequiredArgsConstructor
public class SubscriptionAutomationScheduler {

    private final SubscriptionService subscriptionService;

    /**
     * Runs daily at 08:15 AM to auto-log recurring expenses and send renewal reminders.
     */
    @Scheduled(cron = "0 15 8 * * *")
    public void runDailySubscriptionAutomation() {
        subscriptionService.processDailySubscriptions(LocalDate.now());
    }
}
