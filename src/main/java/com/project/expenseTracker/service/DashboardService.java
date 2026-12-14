package com.project.expenseTracker.service;

import com.project.expenseTracker.dto.CategorySummaryDto;
import com.project.expenseTracker.dto.CreditCardOverviewResponseDto;
import com.project.expenseTracker.dto.DashboardDto;
import com.project.expenseTracker.dto.ExpenseDto;
import com.project.expenseTracker.dto.MonthlyTrendDto;
import com.project.expenseTracker.entity.CreditCardPayment;
import com.project.expenseTracker.entity.Expense;
import com.project.expenseTracker.entity.Month;
import com.project.expenseTracker.entity.Saving;
import com.project.expenseTracker.entity.User;
import com.project.expenseTracker.enums.PaymentMode;
import com.project.expenseTracker.exception.ResourceNotFoundException;
import com.project.expenseTracker.repository.CreditCardPaymentRepository;
import com.project.expenseTracker.repository.ExpenseRepository;
import com.project.expenseTracker.repository.MonthRepository;
import com.project.expenseTracker.repository.SavingRepository;
import com.project.expenseTracker.repository.UserRepository;
import com.project.expenseTracker.security.SecurityUtils;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.*;
import java.util.stream.Collectors;

@Service
@AllArgsConstructor
public class DashboardService {

    private final UserRepository userRepository;
    private final MonthService monthService;
    private final ExpenseService expenseService;
    private final ExpenseRepository expenseRepository;
    private final MonthRepository monthRepository;
    private final SavingRepository savingRepository;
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
                    .pendingReimbursementTotal(0.0)
                    .totalCardUnpaidDue(cardOverview.getTotalUnpaidDue())
                    .nearestCardDueDate(cardOverview.getNearestDueDate())
                    .hasCreditCards(hasCreditCards)
                    .build();
        }

        Month month = monthOptional.get();

        // Get all expenses for the month in a single JOIN FETCH query (avoids lazy N+1 category/event lookups)
        List<Expense> monthExpenses = expenseRepository.findAllByMonthIdInWithDetails(List.of(month.getId()));
        List<CreditCardPayment> monthCardPayments = creditCardPaymentRepository.findByUserIdAndMonthId(userId, month.getId());

        // Calculate totals using personal share (getNetAmount) and true bank cash flow
        Double totalEarning = month.getEarning() != null ? month.getEarning() : 0.0;
        double bankExpenseTotal = monthExpenses.stream()
                .filter(e -> e.getPaymentMode() != PaymentMode.CREDIT_CARD)
                .mapToDouble(Expense::getNetAmount)
                .sum();
        double bankActualCashOutflow = monthExpenses.stream()
                .filter(e -> e.getPaymentMode() != PaymentMode.CREDIT_CARD)
                .mapToDouble(e -> e.isReimbursed()
                        ? e.getNetAmount()
                        : (e.getAmount() != null ? e.getAmount() : 0.0))
                .sum();
        double creditCardExpenseTotal = monthExpenses.stream()
                .filter(e -> e.getPaymentMode() == PaymentMode.CREDIT_CARD)
                .mapToDouble(Expense::getNetAmount)
                .sum();
        double pendingReimbursementTotal = monthExpenses.stream()
                .filter(e -> !e.isReimbursed() && e.getReimbursableAmount() != null && e.getReimbursableAmount() > 0)
                .mapToDouble(e -> Math.min(
                        e.getAmount() != null ? e.getAmount() : 0,
                        e.getReimbursableAmount()))
                .sum();
        double cardBillsPaidTotal = monthCardPayments.stream()
                .mapToDouble(p -> p.getAmountPaid() != null ? p.getAmountPaid() : 0.0)
                .sum();

        Double totalExpense = bankExpenseTotal + creditCardExpenseTotal;
        Double balance = totalEarning - totalExpense;
        double cashFlowBalance = totalEarning - bankActualCashOutflow - cardBillsPaidTotal;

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
                .pendingReimbursementTotal(pendingReimbursementTotal)
                .totalCardUnpaidDue(cardOverview.getTotalUnpaidDue())
                .nearestCardDueDate(cardOverview.getNearestDueDate())
                .hasCreditCards(hasCreditCards)
                .build();
    }

    public List<MonthlyTrendDto> getMonthlyTrends(Long userId, Integer monthsLimit) {
        securityUtils.verifyUserAccess(userId);
        int limit = (monthsLimit != null && monthsLimit > 0) ? Math.min(monthsLimit, 24) : 12;

        List<Month> allMonths = monthRepository.findByUserId(userId);
        if (allMonths == null || allMonths.isEmpty()) {
            return Collections.emptyList();
        }

        List<Month> recentDesc = allMonths.stream()
                .filter(m -> m.getYearNum() != null && m.getMonthNum() != null)
                .sorted(Comparator.comparing((Month m) -> YearMonth.of(m.getYearNum(), m.getMonthNum())).reversed())
                .limit(limit)
                .toList();
        if (recentDesc.isEmpty()) {
            return Collections.emptyList();
        }

        List<Month> chronological = new ArrayList<>(recentDesc);
        Collections.reverse(chronological);

        List<Long> monthIds = chronological.stream().map(Month::getId).toList();
        Map<Long, Double> expensesByMonth = expenseRepository.findAllByMonthIdInWithDetails(monthIds).stream()
                .collect(Collectors.groupingBy(
                        e -> e.getMonth().getId(),
                        Collectors.summingDouble(Expense::getNetAmount)
                ));
        Map<Long, Double> savingsByMonth = savingRepository.findAllByMonthIdInWithDetails(monthIds).stream()
                .collect(Collectors.groupingBy(
                        s -> s.getMonth().getId(),
                        Collectors.summingDouble(s -> s.getAmount() != null ? s.getAmount() : 0.0)
                ));
        Map<Long, Double> cardBillsByMonth = creditCardPaymentRepository.findByUserIdAndMonthIdIn(userId, monthIds).stream()
                .collect(Collectors.groupingBy(
                        p -> p.getMonth().getId(),
                        Collectors.summingDouble(p -> p.getAmountPaid() != null ? p.getAmountPaid() : 0.0)
                ));

        return chronological.stream()
                .map(m -> {
                    YearMonth ym = YearMonth.of(m.getYearNum(), m.getMonthNum());
                    double income = m.getEarning() != null ? m.getEarning() : 0.0;
                    double expenses = expensesByMonth.getOrDefault(m.getId(), 0.0);
                    double savings = savingsByMonth.getOrDefault(m.getId(), 0.0);
                    double cardBills = cardBillsByMonth.getOrDefault(m.getId(), 0.0);
                    String label = ym.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
                            + " '" + String.format("%02d", ym.getYear() % 100);
                    return MonthlyTrendDto.builder()
                            .yearMonth(ym)
                            .monthLabel(label)
                            .income(income)
                            .expenses(expenses)
                            .savings(savings)
                            .cardBillsPaid(cardBills)
                            .netSurplus(income - expenses)
                            .build();
                })
                .toList();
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
                                            .mapToDouble(Expense::getNetAmount)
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
