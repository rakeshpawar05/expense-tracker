package com.project.expenseTracker.service;

import com.project.expenseTracker.dto.*;
import com.project.expenseTracker.entity.*;
import com.project.expenseTracker.enums.BillAdjustmentType;
import com.project.expenseTracker.enums.PaymentMode;
import com.project.expenseTracker.exception.DuplicateResourceException;
import com.project.expenseTracker.exception.InvalidRequestException;
import com.project.expenseTracker.exception.ResourceNotFoundException;
import com.project.expenseTracker.repository.*;
import com.project.expenseTracker.security.SecurityUtils;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CreditCardService {

    private final CreditCardRepository creditCardRepository;
    private final CreditCardPaymentRepository creditCardPaymentRepository;
    private final ExpenseRepository expenseRepository;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final MonthService monthService;
    private final SecurityUtils securityUtils;

    public CreditCardOverviewResponseDto getCardsOverview(Long userId) {
        securityUtils.verifyUserAccess(userId);
        List<CreditCard> cards = creditCardRepository.findByUserIdAndArchivedFalseOrderByIdAsc(userId);
        if (cards.isEmpty()) {
            return CreditCardOverviewResponseDto.builder()
                    .cards(Collections.emptyList())
                    .totalUnpaidDue(0)
                    .totalStatementDue(0)
                    .totalUnbilled(0)
                    .totalCreditLimit(0)
                    .overallUtilizationPercent(0.0)
                    .build();
        }

        Map<Long, List<Expense>> expensesByCard = expenseRepository
                .findAllByUserIdAndPaymentMode(userId, PaymentMode.CREDIT_CARD)
                .stream()
                .filter(e -> e.getCreditCard() != null)
                .collect(Collectors.groupingBy(e -> e.getCreditCard().getId()));

        Map<Long, List<CreditCardPayment>> paymentsByCard = creditCardPaymentRepository
                .findAllByUserIdWithDetails(userId)
                .stream()
                .collect(Collectors.groupingBy(p -> p.getCreditCard().getId()));

        LocalDate today = LocalDate.now();
        List<CreditCardSummaryDto> summaries = cards.stream()
                .map(card -> computeSummaryForDate(
                        card,
                        expensesByCard.getOrDefault(card.getId(), Collections.emptyList()),
                        paymentsByCard.getOrDefault(card.getId(), Collections.emptyList()),
                        today
                ))
                .toList();

        int totalUnpaid = summaries.stream().mapToInt(CreditCardSummaryDto::getTotalUnpaid).sum();
        int totalStatementDue = summaries.stream().mapToInt(CreditCardSummaryDto::getStatementDue).sum();
        int totalUnbilled = summaries.stream().mapToInt(CreditCardSummaryDto::getUnbilledAmount).sum();
        int totalLimit = summaries.stream()
                .map(CreditCardSummaryDto::getCreditLimit)
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .sum();
        double utilization = totalLimit > 0 ? Math.round((totalUnpaid * 1000.0) / totalLimit) / 10.0 : 0.0;

        Optional<CreditCardSummaryDto> nearestDue = summaries.stream()
                .filter(s -> s.getTotalUnpaid() > 0 && s.getNextDueDate() != null)
                .min(Comparator.comparing(CreditCardSummaryDto::getNextDueDate));

        return CreditCardOverviewResponseDto.builder()
                .cards(summaries)
                .totalUnpaidDue(totalUnpaid)
                .totalStatementDue(totalStatementDue)
                .totalUnbilled(totalUnbilled)
                .totalCreditLimit(totalLimit)
                .overallUtilizationPercent(utilization)
                .nearestDueDate(nearestDue.map(CreditCardSummaryDto::getNextDueDate).orElse(null))
                .nearestDueCardName(nearestDue.map(CreditCardSummaryDto::getName).orElse(null))
                .build();
    }

    @Transactional
    public CreditCardSummaryDto createCard(CreditCardDto dto) {
        securityUtils.verifyUserAccess(dto.getUserId());
        User user = userRepository.findById(dto.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        String cleanName = dto.getName().trim();
        if (creditCardRepository.findByNameIgnoreCaseAndUserIdAndArchivedFalse(cleanName, user.getId()).isPresent()) {
            throw new DuplicateResourceException("A credit card with this name already exists");
        }

        int cycleDay = dto.getBillingCycleDay() != null ? dto.getBillingCycleDay() : 31;
        int dueDay = dto.getDueDay() != null ? dto.getDueDay() : 15;

        CreditCard saved = creditCardRepository.save(CreditCard.builder()
                .name(cleanName)
                .bankName(dto.getBankName() != null && !dto.getBankName().isBlank() ? dto.getBankName().trim() : null)
                .last4Digits(dto.getLast4Digits() != null && !dto.getLast4Digits().isBlank() ? dto.getLast4Digits().trim() : null)
                .creditLimit(dto.getCreditLimit())
                .billingCycleDay(cycleDay)
                .dueDay(dueDay)
                .autoSettle(dto.isAutoSettle())
                .archived(false)
                .createdAt(LocalDateTime.now())
                .user(user)
                .build());

        return computeSummaryForDate(saved, Collections.emptyList(), Collections.emptyList(), LocalDate.now());
    }

    @Transactional
    public CreditCardSummaryDto updateCard(Long cardId, CreditCardDto dto) {
        CreditCard card = creditCardRepository.findById(cardId)
                .orElseThrow(() -> new ResourceNotFoundException("Credit card not found"));
        securityUtils.verifyUserAccess(card.getUser().getId());

        String cleanName = dto.getName().trim();
        Optional<CreditCard> duplicate = creditCardRepository.findByNameIgnoreCaseAndUserIdAndArchivedFalse(
                cleanName, card.getUser().getId());
        if (duplicate.isPresent() && !duplicate.get().getId().equals(cardId)) {
            throw new DuplicateResourceException("A credit card with this name already exists");
        }

        card.setName(cleanName);
        card.setBankName(dto.getBankName() != null && !dto.getBankName().isBlank() ? dto.getBankName().trim() : null);
        card.setLast4Digits(dto.getLast4Digits() != null && !dto.getLast4Digits().isBlank() ? dto.getLast4Digits().trim() : null);
        card.setCreditLimit(dto.getCreditLimit());
        card.setBillingCycleDay(dto.getBillingCycleDay() != null ? dto.getBillingCycleDay() : card.getBillingCycleDay());
        card.setDueDay(dto.getDueDay() != null ? dto.getDueDay() : card.getDueDay());
        card.setAutoSettle(dto.isAutoSettle());

        CreditCard saved = creditCardRepository.save(card);
        List<Expense> expenses = expenseRepository.findAllByCreditCardId(saved.getId());
        List<CreditCardPayment> payments = creditCardPaymentRepository.findAllByCreditCardIdWithDetails(saved.getId());
        return computeSummaryForDate(saved, expenses, payments, LocalDate.now());
    }

    @Transactional
    public void deleteCard(Long cardId) {
        CreditCard card = creditCardRepository.findById(cardId)
                .orElseThrow(() -> new ResourceNotFoundException("Credit card not found"));
        securityUtils.verifyUserAccess(card.getUser().getId());

        boolean hasHistory = expenseRepository.countByCreditCardId(cardId) > 0
                || creditCardPaymentRepository.countByCreditCardId(cardId) > 0;
        if (hasHistory) {
            // Preserve historical expenses and payments cleanly so past monthly cash flows stay intact
            card.setArchived(true);
            card.setAutoSettle(false);
            creditCardRepository.save(card);
        } else {
            creditCardRepository.deleteById(cardId);
        }
    }

    public List<CreditCardPaymentDto> getPayments(Long userId, Long cardId) {
        securityUtils.verifyUserAccess(userId);
        List<CreditCardPayment> payments;
        if (cardId != null) {
            CreditCard card = creditCardRepository.findById(cardId)
                    .orElseThrow(() -> new ResourceNotFoundException("Credit card not found"));
            securityUtils.verifyUserAccess(card.getUser().getId());
            payments = creditCardPaymentRepository.findAllByCreditCardIdWithDetails(cardId);
        } else {
            payments = creditCardPaymentRepository.findAllByUserIdWithDetails(userId);
        }
        return payments.stream().map(CreditCardService::mapPaymentToDto).toList();
    }

    @Transactional
    public CreditCardPaymentDto recordPayment(Long userId, Long cardId, RecordCardPaymentRequest request) {
        securityUtils.verifyUserAccess(userId);
        CreditCard card = creditCardRepository.findById(cardId)
                .orElseThrow(() -> new ResourceNotFoundException("Credit card not found"));
        securityUtils.verifyUserAccess(card.getUser().getId());
        if (card.isArchived()) {
            throw new InvalidRequestException("Cannot record payment on an archived card");
        }
        return recordPaymentInternal(card, request, false);
    }

    @Transactional
    public void deletePayment(Long paymentId) {
        CreditCardPayment payment = creditCardPaymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment record not found"));
        securityUtils.verifyUserAccess(payment.getUser().getId());
        creditCardPaymentRepository.deleteById(paymentId);
    }

    @Transactional
    public void processDueAutopayments(LocalDate today) {
        List<CreditCard> autopayCards = creditCardRepository.findByAutoSettleTrueAndArchivedFalse();
        for (CreditCard card : autopayCards) {
            try {
                List<Expense> expenses = expenseRepository.findAllByCreditCardId(card.getId());
                List<CreditCardPayment> payments = creditCardPaymentRepository.findAllByCreditCardIdWithDetails(card.getId());
                CreditCardSummaryDto summary = computeSummaryForDate(card, expenses, payments, today);

                int statementDue = summary.getStatementDue() != null ? summary.getStatementDue() : 0;
                if (statementDue <= 0 || summary.getLastClosingDate() == null || summary.getNextDueDate() == null) {
                    continue;
                }

                LocalDate lastClosedDueDate = computeClosedCycleDueDate(
                        LocalDate.parse(summary.getLastClosingDate()),
                        card.getBillingCycleDay(),
                        card.getDueDay()
                );
                if (today.isBefore(lastClosedDueDate)) {
                    continue;
                }
                if (creditCardPaymentRepository.existsByCreditCardIdAndStatementCycleKey(card.getId(), summary.getCycleKey())) {
                    continue;
                }

                RecordCardPaymentRequest autoReq = RecordCardPaymentRequest.builder()
                        .amountPaid(statementDue)
                        .paymentDate(lastClosedDueDate.toString())
                        .statementCycleKey(summary.getCycleKey())
                        .note("Auto-settled statement (" + summary.getCycleKey() + ")")
                        .build();
                recordPaymentInternal(card, autoReq, true);
                log.info("Auto-settled ₹{} for card {} (cycle {})", statementDue, card.getId(), summary.getCycleKey());
            } catch (Exception ex) {
                log.error("Failed autopay processing for creditCard {}: {}", card.getId(), ex.getMessage());
            }
        }
    }

    private CreditCardPaymentDto recordPaymentInternal(CreditCard card, RecordCardPaymentRequest request, boolean autoSettled) {
        LocalDate parsedDate;
        try {
            parsedDate = LocalDate.parse(request.getPaymentDate().trim());
        } catch (Exception ex) {
            throw new InvalidRequestException("Invalid payment date format. Expected YYYY-MM-DD");
        }

        int amountPaid = request.getAmountPaid() != null ? request.getAmountPaid() : 0;
        int rawAdjustment = request.getAdjustmentAmount() != null ? request.getAdjustmentAmount() : 0;
        BillAdjustmentType adjType = request.getAdjustmentType() != null ? request.getAdjustmentType() : BillAdjustmentType.NONE;

        if (amountPaid < 0) {
            throw new InvalidRequestException("Payment amount must be 0 or greater");
        }

        int statementCreditAmount = 0;
        Long adjustmentExpenseId = null;

        User user = card.getUser();
        YearMonth targetYearMonth = YearMonth.from(parsedDate);
        Month paymentMonth = monthService.getOrCreateMonthEntity(user, targetYearMonth);

        if (rawAdjustment > 0) {
            if (adjType == BillAdjustmentType.CASHBACK_CREDIT) {
                throw new InvalidRequestException("Positive adjustment cannot use CASHBACK_CREDIT type");
            }
            String defaultDesc = adjType == BillAdjustmentType.EMI
                    ? card.getName() + " EMI Charge"
                    : card.getName() + " Interest / Bank Fee";
            String desc = request.getAdjustmentDescription() != null && !request.getAdjustmentDescription().isBlank()
                    ? request.getAdjustmentDescription().trim()
                    : defaultDesc;

            String catName = request.getAdjustmentCategoryName() != null && !request.getAdjustmentCategoryName().isBlank()
                    ? request.getAdjustmentCategoryName().trim()
                    : (adjType == BillAdjustmentType.EMI ? "EMI" : "Card Fees & Interest");

            Category category = categoryRepository
                    .findByNameIgnoreCaseAndMonthIdAndUserId(catName, paymentMonth.getId(), user.getId())
                    .orElseGet(() -> categoryRepository.save(Category.builder()
                            .name(catName)
                            .month(paymentMonth)
                            .user(user)
                            .build()));

            Expense adjExpense = expenseRepository.save(Expense.builder()
                    .description(desc)
                    .amount(rawAdjustment)
                    .date(parsedDate.toString())
                    .month(paymentMonth)
                    .category(category)
                    .user(user)
                    .paymentMode(PaymentMode.CREDIT_CARD)
                    .creditCard(card)
                    .build());
            adjustmentExpenseId = adjExpense.getId();
        } else if (rawAdjustment < 0) {
            statementCreditAmount = Math.abs(rawAdjustment);
        }

        if (amountPaid == 0 && statementCreditAmount == 0) {
            throw new InvalidRequestException("Payment amount or statement credit must be greater than 0");
        }

        CreditCardPayment savedPayment = creditCardPaymentRepository.save(CreditCardPayment.builder()
                .user(user)
                .creditCard(card)
                .month(paymentMonth)
                .amountPaid(amountPaid)
                .statementCreditAmount(statementCreditAmount)
                .paymentDate(parsedDate.toString())
                .statementCycleKey(request.getStatementCycleKey())
                .autoSettled(autoSettled)
                .note(request.getNote() != null && !request.getNote().isBlank() ? request.getNote().trim() : null)
                .createdAt(LocalDateTime.now())
                .build());

        CreditCardPaymentDto dto = mapPaymentToDto(savedPayment);
        dto.setAdjustmentExpenseId(adjustmentExpenseId);
        return dto;
    }

    public CreditCardSummaryDto computeSummaryForDate(
            CreditCard card,
            List<Expense> cardExpenses,
            List<CreditCardPayment> cardPayments,
            LocalDate referenceDate) {

        int cycleDay = card.getBillingCycleDay() != null ? card.getBillingCycleDay() : 31;
        int dueDay = card.getDueDay() != null ? card.getDueDay() : 15;

        YearMonth refYm = YearMonth.from(referenceDate);
        LocalDate thisMonthClose = clampedDate(refYm, cycleDay);

        LocalDate lastClosingDate;
        LocalDate nextClosingDate;
        if (!referenceDate.isBefore(thisMonthClose)) {
            lastClosingDate = thisMonthClose;
            nextClosingDate = clampedDate(refYm.plusMonths(1), cycleDay);
        } else {
            lastClosingDate = clampedDate(refYm.minusMonths(1), cycleDay);
            nextClosingDate = thisMonthClose;
        }

        String closingCutoff = lastClosingDate.toString();
        int totalCharges = cardExpenses.stream()
                .mapToInt(e -> e.getAmount() != null ? e.getAmount() : 0)
                .sum();
        int closedCharges = cardExpenses.stream()
                .filter(e -> e.getDate() != null && e.getDate().compareTo(closingCutoff) <= 0)
                .mapToInt(e -> e.getAmount() != null ? e.getAmount() : 0)
                .sum();

        int totalSettled = cardPayments.stream()
                .mapToInt(p -> (p.getAmountPaid() != null ? p.getAmountPaid() : 0)
                        + (p.getStatementCreditAmount() != null ? p.getStatementCreditAmount() : 0))
                .sum();

        int totalUnpaid = Math.max(0, totalCharges - totalSettled);
        int statementDue = Math.max(0, closedCharges - totalSettled);
        int unbilledAmount = Math.max(0, totalUnpaid - statementDue);

        LocalDate closedCycleDueDate = computeClosedCycleDueDate(lastClosingDate, cycleDay, dueDay);
        LocalDate nextCycleDueDate = computeClosedCycleDueDate(nextClosingDate, cycleDay, dueDay);

        LocalDate displayDueDate = statementDue > 0 ? closedCycleDueDate : nextCycleDueDate;
        boolean overdue = statementDue > 0 && referenceDate.isAfter(closedCycleDueDate);
        boolean dueSoon = statementDue > 0 && !overdue && !referenceDate.plusDays(5).isBefore(closedCycleDueDate);

        Double utilizationPercent = card.getCreditLimit() != null && card.getCreditLimit() > 0
                ? Math.round((totalUnpaid * 1000.0) / card.getCreditLimit()) / 10.0
                : 0.0;

        return CreditCardSummaryDto.builder()
                .id(card.getId())
                .userId(card.getUser().getId())
                .name(card.getName())
                .bankName(card.getBankName())
                .last4Digits(card.getLast4Digits())
                .creditLimit(card.getCreditLimit())
                .billingCycleDay(cycleDay)
                .dueDay(dueDay)
                .autoSettle(card.isAutoSettle())
                .statementDue(statementDue)
                .unbilledAmount(unbilledAmount)
                .totalUnpaid(totalUnpaid)
                .utilizationPercent(utilizationPercent)
                .cycleKey(YearMonth.from(lastClosingDate).toString())
                .lastClosingDate(lastClosingDate.toString())
                .nextClosingDate(nextClosingDate.toString())
                .nextDueDate(displayDueDate.toString())
                .dueSoon(dueSoon)
                .overdue(overdue)
                .build();
    }

    private LocalDate computeClosedCycleDueDate(LocalDate closingDate, int cycleDay, int dueDay) {
        YearMonth closeYm = YearMonth.from(closingDate);
        YearMonth dueYm = dueDay <= cycleDay ? closeYm.plusMonths(1) : closeYm;
        return clampedDate(dueYm, dueDay);
    }

    private LocalDate clampedDate(YearMonth ym, int dayOfMonth) {
        return ym.atDay(Math.min(Math.max(dayOfMonth, 1), ym.lengthOfMonth()));
    }

    public static CreditCardPaymentDto mapPaymentToDto(CreditCardPayment p) {
        Month m = p.getMonth();
        YearMonth ym = m != null && m.getYearNum() != null && m.getMonthNum() != null
                ? YearMonth.of(m.getYearNum(), m.getMonthNum())
                : null;
        return CreditCardPaymentDto.builder()
                .id(p.getId())
                .creditCardId(p.getCreditCard().getId())
                .creditCardName(p.getCreditCard().getName())
                .monthId(m != null ? m.getId() : null)
                .monthName(MonthService.formatMonthDisplayName(m))
                .yearMonth(ym)
                .amountPaid(p.getAmountPaid())
                .statementCreditAmount(p.getStatementCreditAmount())
                .paymentDate(p.getPaymentDate())
                .statementCycleKey(p.getStatementCycleKey())
                .autoSettled(p.isAutoSettled())
                .note(p.getNote())
                .build();
    }
}
