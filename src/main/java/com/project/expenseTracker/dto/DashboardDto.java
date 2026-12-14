package com.project.expenseTracker.dto;

import lombok.*;

import java.time.YearMonth;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class DashboardDto {

    private String monthName;
    private Integer monthYear;
    private YearMonth yearMonth;
    private Double totalEarning;
    private Double totalExpense;
    private Double balance;
    private List<ExpenseDto> topExpenses;
    private List<CategorySummaryDto> categoryBreakdown;
    private Integer totalTransactions;
    private Double bankExpenseTotal;
    private Double creditCardExpenseTotal;
    private Double cardBillsPaidTotal;
    private Double cashFlowBalance;
    private Double pendingReimbursementTotal;
    private Integer totalCardUnpaidDue;
    private String nearestCardDueDate;
    private boolean hasCreditCards;

}

