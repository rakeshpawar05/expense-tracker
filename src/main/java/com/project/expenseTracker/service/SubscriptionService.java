package com.project.expenseTracker.service;

import com.project.expenseTracker.dto.ExpenseDto;
import com.project.expenseTracker.dto.SubscriptionDto;
import com.project.expenseTracker.dto.SubscriptionSummaryDto;
import com.project.expenseTracker.entity.CreditCard;
import com.project.expenseTracker.entity.Subscription;
import com.project.expenseTracker.entity.User;
import com.project.expenseTracker.enums.PaymentMode;
import com.project.expenseTracker.exception.InvalidRequestException;
import com.project.expenseTracker.exception.ResourceNotFoundException;
import com.project.expenseTracker.repository.CreditCardRepository;
import com.project.expenseTracker.repository.SubscriptionRepository;
import com.project.expenseTracker.repository.UserRepository;
import com.project.expenseTracker.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class SubscriptionService {

    private final SubscriptionRepository subscriptionRepository;
    private final UserRepository userRepository;
    private final CreditCardRepository creditCardRepository;
    private final ExpenseService expenseService;
    private final EmailService emailService;
    private final SecurityUtils securityUtils;

    public SubscriptionSummaryDto getSubscriptionSummary(Long userId, YearMonth targetYm) {
        securityUtils.verifyUserAccess(userId);
        LocalDate today = LocalDate.now();
        YearMonth ym = targetYm != null ? targetYm : YearMonth.from(today);

        List<Subscription> subscriptions = subscriptionRepository.findByUserIdOrderByBillingDayAsc(userId);

        double totalMonthlyCommitment = 0.0;
        int activeCount = 0;
        int pausedCount = 0;
        int dueSoonCount = 0;

        List<SubscriptionDto> dtos = new ArrayList<>();

        for (Subscription sub : subscriptions) {
            boolean isActive = "ACTIVE".equalsIgnoreCase(sub.getStatus());
            if (isActive) {
                activeCount++;
                double monthlyEquivalent = calculateMonthlyEquivalent(sub.getAmount(), sub.getBillingCycle());
                totalMonthlyCommitment += monthlyEquivalent;
            } else {
                pausedCount++;
            }

            int billingDay = sub.getBillingDay() != null ? sub.getBillingDay() : 1;
            int safeDay = Math.min(billingDay, ym.lengthOfMonth());
            LocalDate dueDateThisMonth = ym.atDay(safeDay);

            long daysUntil = ChronoUnit.DAYS.between(today, dueDateThisMonth);
            boolean isLoggedThisMonth = sub.getLastBilledDate() != null && sub.getLastBilledDate().startsWith(ym.toString());
            boolean isDueSoon = isActive && !isLoggedThisMonth && daysUntil >= 0 && daysUntil <= 7;
            boolean isOverdue = isActive && !isLoggedThisMonth && daysUntil < 0;

            if (isDueSoon) {
                dueSoonCount++;
            }

            SubscriptionDto dto = SubscriptionDto.builder()
                    .id(sub.getId())
                    .name(sub.getName())
                    .amount(sub.getAmount())
                    .billingCycle(sub.getBillingCycle() != null ? sub.getBillingCycle() : "MONTHLY")
                    .billingDay(billingDay)
                    .categoryName(sub.getCategoryName())
                    .paymentMethod(sub.getPaymentMethod())
                    .status(sub.getStatus() != null ? sub.getStatus() : "ACTIVE")
                    .lastBilledDate(sub.getLastBilledDate())
                    .nextDueDate(dueDateThisMonth.toString())
                    .notes(sub.getNotes())
                    .autoLog(sub.isAutoLog())
                    .reminderEmailEnabled(sub.isReminderEmailEnabled())
                    .creditCardId(sub.getCreditCard() != null && !sub.getCreditCard().isArchived() ? sub.getCreditCard().getId() : null)
                    .creditCardName(sub.getCreditCard() != null && !sub.getCreditCard().isArchived() ? sub.getCreditCard().getName() : null)
                    .userId(userId)
                    .daysUntilDue((int) daysUntil)
                    .isDueSoon(isDueSoon)
                    .isOverdue(isOverdue)
                    .isLoggedThisMonth(isLoggedThisMonth)
                    .build();

            dtos.add(dto);
        }

        double totalAnnualCommitment = totalMonthlyCommitment * 12.0;

        return SubscriptionSummaryDto.builder()
                .totalMonthlyCommitment((double) Math.round(totalMonthlyCommitment))
                .totalAnnualCommitment((double) Math.round(totalAnnualCommitment))
                .activeCount(activeCount)
                .pausedCount(pausedCount)
                .dueSoonCount(dueSoonCount)
                .subscriptions(dtos)
                .build();
    }

    @Transactional
    public SubscriptionDto createSubscription(SubscriptionDto dto) {
        securityUtils.verifyUserAccess(dto.getUserId());
        User user = userRepository.findById(dto.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + dto.getUserId()));

        CreditCard card = resolveCreditCard(user.getId(), dto.getCreditCardId());
        String paymentLabel = dto.getPaymentMethod() != null && !dto.getPaymentMethod().isBlank()
                ? dto.getPaymentMethod().trim()
                : (card != null ? card.getName() : "AutoPay");

        Subscription subscription = Subscription.builder()
                .name(dto.getName().trim())
                .amount(dto.getAmount())
                .billingCycle(dto.getBillingCycle() != null ? dto.getBillingCycle().toUpperCase() : "MONTHLY")
                .billingDay(dto.getBillingDay() != null ? Math.max(1, Math.min(31, dto.getBillingDay())) : 1)
                .categoryName(dto.getCategoryName() != null ? dto.getCategoryName().trim() : "Bills")
                .paymentMethod(paymentLabel)
                .status(dto.getStatus() != null ? dto.getStatus().toUpperCase() : "ACTIVE")
                .notes(dto.getNotes())
                .autoLog(dto.isAutoLog())
                .reminderEmailEnabled(dto.isReminderEmailEnabled())
                .creditCard(card)
                .user(user)
                .build();

        Subscription saved = subscriptionRepository.save(subscription);
        return mapEntityToDto(saved);
    }

    @Transactional
    public SubscriptionDto updateSubscription(Long id, SubscriptionDto dto) {
        securityUtils.verifyUserAccess(dto.getUserId());
        Subscription subscription = subscriptionRepository.findByIdAndUserId(id, dto.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Subscription not found with id: " + id));

        subscription.setName(dto.getName().trim());
        subscription.setAmount(dto.getAmount());
        if (dto.getBillingCycle() != null) {
            subscription.setBillingCycle(dto.getBillingCycle().toUpperCase());
        }
        if (dto.getBillingDay() != null) {
            subscription.setBillingDay(Math.max(1, Math.min(31, dto.getBillingDay())));
        }
        if (dto.getCategoryName() != null) {
            subscription.setCategoryName(dto.getCategoryName().trim());
        }
        if (dto.getPaymentMethod() != null) {
            subscription.setPaymentMethod(dto.getPaymentMethod().trim());
        }
        if (dto.getStatus() != null) {
            subscription.setStatus(dto.getStatus().toUpperCase());
        }
        subscription.setNotes(dto.getNotes());
        subscription.setAutoLog(dto.isAutoLog());
        subscription.setReminderEmailEnabled(dto.isReminderEmailEnabled());
        subscription.setCreditCard(resolveCreditCard(dto.getUserId(), dto.getCreditCardId()));

        Subscription saved = subscriptionRepository.save(subscription);
        return mapEntityToDto(saved);
    }

    private CreditCard resolveCreditCard(Long userId, Long creditCardId) {
        if (creditCardId == null) {
            return null;
        }
        CreditCard card = creditCardRepository.findById(creditCardId)
                .orElseThrow(() -> new ResourceNotFoundException("Credit card not found"));
        if (!card.getUser().getId().equals(userId)) {
            throw new InvalidRequestException("Credit card does not belong to user");
        }
        if (card.isArchived()) {
            throw new InvalidRequestException("Cannot link subscription to an archived card");
        }
        return card;
    }

    @Transactional
    public void deleteSubscription(Long id, Long userId) {
        securityUtils.verifyUserAccess(userId);
        Subscription subscription = subscriptionRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Subscription not found with id: " + id));
        subscriptionRepository.delete(subscription);
    }

    @Transactional
    public SubscriptionDto toggleStatus(Long id, Long userId) {
        securityUtils.verifyUserAccess(userId);
        Subscription subscription = subscriptionRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Subscription not found with id: " + id));

        String newStatus = "ACTIVE".equalsIgnoreCase(subscription.getStatus()) ? "PAUSED" : "ACTIVE";
        subscription.setStatus(newStatus);
        Subscription saved = subscriptionRepository.save(subscription);
        return mapEntityToDto(saved);
    }

    @Transactional
    public long logSubscriptionExpense(Long id, Long userId, YearMonth requestedYm) {
        securityUtils.verifyUserAccess(userId);
        Subscription subscription = subscriptionRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Subscription not found with id: " + id));

        YearMonth ym = requestedYm != null ? requestedYm : YearMonth.now();
        int billingDay = subscription.getBillingDay() != null ? subscription.getBillingDay() : LocalDate.now().getDayOfMonth();
        int safeDay = Math.min(billingDay, ym.lengthOfMonth());
        LocalDate expenseDate = ym.atDay(safeDay);
        return logSubscriptionForDate(subscription, expenseDate, true);
    }

    @Transactional
    public void processDailySubscriptions(LocalDate today) {
        List<Subscription> subs = subscriptionRepository.findAllActiveAutomatedWithUserAndCard();
        for (Subscription sub : subs) {
            try {
                LocalDate dueDate = computeNextDueDate(today, sub);
                if (sub.isAutoLog() && !today.isBefore(dueDate)) {
                    logSubscriptionForDate(sub, dueDate, false);
                    continue;
                }
                User user = sub.getUser();
                if (sub.isReminderEmailEnabled() && user != null
                        && user.isEmailVerified() && user.isSubscriptionRemindersEnabled()) {
                    long daysUntil = ChronoUnit.DAYS.between(today, dueDate);
                    String cycleKey = dueDate.toString();
                    if (daysUntil >= 0 && daysUntil <= 3 && !cycleKey.equals(sub.getLastReminderCycle())) {
                        String payLabel = sub.getCreditCard() != null && !sub.getCreditCard().isArchived()
                                ? sub.getCreditCard().getName()
                                : sub.getPaymentMethod();
                        boolean sent = emailService.sendSubscriptionReminderEmail(
                                user.getEmail(),
                                user.getName(),
                                sub.getName(),
                                sub.getAmount() != null ? sub.getAmount() : 0,
                                dueDate.toString(),
                                payLabel
                        );
                        if (sent) {
                            sub.setLastReminderCycle(cycleKey);
                            subscriptionRepository.save(sub);
                        }
                    }
                }
            } catch (Exception ex) {
                log.error("Failed subscription automation for sub {}: {}", sub.getId(), ex.getMessage());
            }
        }
    }

    private long logSubscriptionForDate(Subscription subscription, LocalDate expenseDate, boolean useSecuredPath) {
        YearMonth ym = YearMonth.from(expenseDate);
        String formattedMonthName = MonthService.formatMonthTitleCase(ym.getMonth()) + "," + ym.getYear();
        CreditCard card = subscription.getCreditCard();
        boolean useCard = card != null && !card.isArchived();

        ExpenseDto expenseDto = ExpenseDto.builder()
                .description(subscription.getName() + " (Recurring)")
                .amount(subscription.getAmount())
                .date(expenseDate.toString())
                .monthName(formattedMonthName)
                .yearMonth(ym)
                .categoryName(subscription.getCategoryName() != null ? subscription.getCategoryName() : "Bills")
                .userId(subscription.getUser().getId())
                .paymentMode(useCard ? PaymentMode.CREDIT_CARD : PaymentMode.BANK)
                .creditCardId(useCard ? card.getId() : null)
                .build();

        long expenseId = useSecuredPath
                ? expenseService.createExpense(expenseDto)
                : expenseService.createExpenseForUser(subscription.getUser(), expenseDto);

        subscription.setLastBilledDate(expenseDate.toString());
        subscriptionRepository.save(subscription);
        log.info("Logged recurring subscription '{}' as expense id: {} on {}", subscription.getName(), expenseId, expenseDate);
        return expenseId;
    }

    public LocalDate computeNextDueDate(LocalDate today, Subscription sub) {
        int billingDay = sub.getBillingDay() != null ? sub.getBillingDay() : 1;
        String cycle = sub.getBillingCycle() != null ? sub.getBillingCycle().toUpperCase() : "MONTHLY";
        if (sub.getLastBilledDate() == null || sub.getLastBilledDate().isBlank()) {
            YearMonth ym = YearMonth.from(today);
            return ym.atDay(Math.min(billingDay, ym.lengthOfMonth()));
        }
        LocalDate last = LocalDate.parse(sub.getLastBilledDate());
        return switch (cycle) {
            case "WEEKLY" -> last.plusWeeks(1);
            case "QUARTERLY" -> {
                YearMonth nextYm = YearMonth.from(last).plusMonths(3);
                yield nextYm.atDay(Math.min(billingDay, nextYm.lengthOfMonth()));
            }
            case "YEARLY", "ANNUAL" -> {
                YearMonth nextYm = YearMonth.from(last).plusYears(1);
                yield nextYm.atDay(Math.min(billingDay, nextYm.lengthOfMonth()));
            }
            default -> {
                YearMonth nextYm = YearMonth.from(last).plusMonths(1);
                yield nextYm.atDay(Math.min(billingDay, nextYm.lengthOfMonth()));
            }
        };
    }

    private double calculateMonthlyEquivalent(int amount, String cycle) {
        if (cycle == null) return amount;
        return switch (cycle.toUpperCase()) {
            case "YEARLY", "ANNUAL" -> amount / 12.0;
            case "QUARTERLY" -> amount / 3.0;
            case "WEEKLY" -> amount * 4.33;
            default -> amount;
        };
    }

    private SubscriptionDto mapEntityToDto(Subscription sub) {
        return SubscriptionDto.builder()
                .id(sub.getId())
                .name(sub.getName())
                .amount(sub.getAmount())
                .billingCycle(sub.getBillingCycle())
                .billingDay(sub.getBillingDay())
                .categoryName(sub.getCategoryName())
                .paymentMethod(sub.getPaymentMethod())
                .status(sub.getStatus())
                .lastBilledDate(sub.getLastBilledDate())
                .nextDueDate(sub.getNextDueDate())
                .notes(sub.getNotes())
                .autoLog(sub.isAutoLog())
                .reminderEmailEnabled(sub.isReminderEmailEnabled())
                .creditCardId(sub.getCreditCard() != null && !sub.getCreditCard().isArchived() ? sub.getCreditCard().getId() : null)
                .creditCardName(sub.getCreditCard() != null && !sub.getCreditCard().isArchived() ? sub.getCreditCard().getName() : null)
                .userId(sub.getUser() != null ? sub.getUser().getId() : null)
                .build();
    }
}
