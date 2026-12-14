package com.project.expenseTracker.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.time.YearMonth;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class CategoryDto {

    private Long id;

    @NotBlank(message = "Category name is required")
    private String name;

    @NotNull(message = "UserId is required")
    private Long userId;

    private String monthName;
    private YearMonth yearMonth;

    private Integer monthlyBudget;
    private Boolean clearBudget;
    private Double spentAmount;
    private Double budgetPercent;
    private Integer alertSentPct;

    private List<ExpenseDto> expenses;

    private List<SavingDto> savings;
}
