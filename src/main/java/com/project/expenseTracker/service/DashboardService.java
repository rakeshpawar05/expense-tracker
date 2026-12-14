package com.project.expenseTracker.service;

import com.project.expenseTracker.dto.CategorySummaryDto;
import com.project.expenseTracker.dto.CreditCardOverviewResponseDto;
import com.project.expenseTracker.dto.DashboardDto;
import com.project.expenseTracker.dto.ExpenseDto;
import com.project.expenseTracker.entity.CreditCardPayment;
import com.project.expenseTracker.entity.Expense;
import com.project.expenseTracker.entity.Month;
import com.project.expenseTracker.entity.User;
import com.project.expenseTracker.enums.PaymentMode;
import com.project.expenseTracker.exception.ResourceNotFoundException;
import com.project.expenseTracker.repository.CreditCardPaymentRepository;
import com.project.expenseTracker.repository.ExpenseRepository;
import com.project.expenseTracker.repository.UserRepository;
import com.project.expenseTracker.security.SecurityUtils;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;

@Service
@AllArgsConstructor
public class DashboardService {

    private final UserRepository userRepository;
    private final MonthService monthService;
    private final ExpenseService expenseService;
    private final ExpenseRepository expenseRepository;
    private final CreditCardPaymentRepository creditCardPaymentRepository;
    private final CreditCardService creditCardService;
    private final SecurityUtils securityUtils;

    /**
     * Get complete dashboard data for a user in a specific month
     * Returns: month summary, total earnings, total expenses, balance, top 5 expenses, and category breakdown
     */
    public DashboardDto getDashboardData(Long userId, YearMonth yearMonth) {
        securityUtils.verifyUserAccess(userId);
        User user = userRepository.findById(userId).orElseThrow(
                () -> new ResourceNotFoundException("User not found")
        );

        CreditCardOverviewResponseDto cardOverview = creditCardService.getCardsOverview(userId);
        boolean hasCreditCards = cardOverview.getCards() != null && !cardOverview.getCards().isEmpty();

        Optional<Month> monthOptional = monthService.getMonthByUserIdAndYearMonth(userId, yearMonth);
        if (monthOptional.isEmpty()) {
            return DashboardDto.builder()
                    .monthName(yearMonth != null ? yearMonth.getMonth().name() : null)
                    .monthYear(yearMonth != null ? yearMonth.getYear() : null)
                    .yearMonth(yearMonth)
                    .totalEarning(0.0)
                    .totalExpense(0.0)
                    .balance(0.0)
                    .topExpenses(Collections.emptyList())
                    .categoryBreakdown(Collections.emptyList())
                    .totalTransactions(0)
                    .bankExpenseTotal(0.0)
                    .creditCardExpenseTotal(0.0)
                    .cardBillsPaidTotal(0.0)
                    .cashFlowBalance(0.0)
                    .totalCardUnpaidDue(cardOverview.getTotalUnpaidDue())
                    .nearestCardDueDate(cardOverview.getNearestDueDate())
                    .hasCreditCards(hasCreditCards)
                    .build();
        }

        Month month = monthOptional.get();

        // Get all expenses for the month in a single JOIN FETCH query (avoids lazy N+1 category/event lookups)
        List<Expense> monthExpenses = expenseRepository.findAllByMonthIdInWithDetails(List.of(month.getId()));
        List<CreditCardPayment> monthCardPayments = creditCardPaymentRepository.findByUserIdAndMonthId(userId, month.getId());

        // Calculate totals
        Double totalEarning = month.getEarning() != null ? month.getEarning() : 0.0;
        double bankExpenseTotal = monthExpenses.stream()
                .filter(e -> e.getPaymentMode() != PaymentMode.CREDIT_CARD)
                .mapToDouble(e -> e.getAmount() != null ? e.getAmount() : 0.0)
                .sum();
        double creditCardExpenseTotal = monthExpenses.stream()
                .filter(e -> e.getPaymentMode() == PaymentMode.CREDIT_CARD)
                .mapToDouble(e -> e.getAmount() != null ? e.getAmount() : 0.0)
                .sum();
        double cardBillsPaidTotal = monthCardPayments.stream()
                .mapToDouble(p -> p.getAmountPaid() != null ? p.getAmountPaid() : 0.0)
                .sum();

        Double totalExpense = bankExpenseTotal + creditCardExpenseTotal;
        Double balance = totalEarning - totalExpense;
        double cashFlowBalance = totalEarning - bankExpenseTotal - cardBillsPaidTotal;

        // Get top 5 expenses
        List<ExpenseDto> topExpenses = monthExpenses.stream()
                .sorted(Comparator.comparing(Expense::getAmount).reversed())
                .limit(5)
                .map(ExpenseService::mapEntityToDTo)
                .toList();

        // Build category breakdown
        List<CategorySummaryDto> categoryBreakdown = buildCategoryBreakdown(monthExpenses);

        return DashboardDto.builder()
                .monthName(month.getName())
                .monthYear(month.getYear())
                .yearMonth(YearMonth.of(month.getYearNum(), month.getMonthNum()))
                .totalEarning(totalEarning)
                .totalExpense(totalExpense)
                .balance(balance)
                .topExpenses(topExpenses)
                .categoryBreakdown(categoryBreakdown)
                .totalTransactions(monthExpenses.size())
                .bankExpenseTotal(bankExpenseTotal)
                .creditCardExpenseTotal(creditCardExpenseTotal)
                .cardBillsPaidTotal(cardBillsPaidTotal)
                .cashFlowBalance(cashFlowBalance)
                .totalCardUnpaidDue(cardOverview.getTotalUnpaidDue())
                .nearestCardDueDate(cardOverview.getNearestDueDate())
                .hasCreditCards(hasCreditCards)
                .build();
    }

    /**
     * Build category-wise breakdown of expenses
     */
    private List<CategorySummaryDto> buildCategoryBreakdown(List<Expense> expenses) {
        return expenses.stream()
                .filter(expense -> expense.getCategory() != null)
                .collect(Collectors.groupingBy(
                        expense -> expense.getCategory().getName(),
                        Collectors.collectingAndThen(
                                Collectors.toList(),
                                categoryExpenses -> {
                                    Double totalAmount = categoryExpenses.stream()
                                             .mapToDouble(e -> e.getAmount() != null ? e.getAmount() : 0.0)
                                            .sum();
                                    return CategorySummaryDto.builder()
                                            .categoryName(categoryExpenses.get(0).getCategory().getName())
                                            .totalAmount(totalAmount)
                                            .expenseCount(categoryExpenses.size())
                                            .build();
                                }
                        )
                ))
                .values()
                .stream()
                .sorted(Comparator.comparing(CategorySummaryDto::getTotalAmount).reversed())
                .toList();
    }
}
