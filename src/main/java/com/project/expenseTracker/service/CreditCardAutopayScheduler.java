package com.project.expenseTracker.service;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

@Component
@RequiredArgsConstructor
public class CreditCardAutopayScheduler {

    private final CreditCardService creditCardService;

    /**
     * Checks daily at 01:00 AM whether any autopay-enabled credit card has a closed
     * statement due today or earlier that hasn't been settled yet.
     */
    @Scheduled(cron = "0 0 1 * * *")
    public void runDailyAutopay() {
        creditCardService.processDueAutopayments(LocalDate.now());
    }
}
