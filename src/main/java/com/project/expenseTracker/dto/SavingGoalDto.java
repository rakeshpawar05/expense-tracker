package com.project.expenseTracker.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SavingGoalDto {

    private Long id;

    @NotNull(message = "userId is required")
    private Long userId;

    @NotBlank(message = "Goal name is required")
    @Size(min = 2, max = 100, message = "Goal name must be between 2 and 100 characters")
    private String name;

    @NotNull(message = "Target amount is required")
    @Min(value = 1, message = "Target amount must be at least 1")
    private Integer targetAmount;

    private String targetDate;

    @Size(max = 255)
    private String notes;

    // Derived progress telemetry
    private Integer savedAmount;
    private Integer remainingAmount;
    private Double progressPercent;
    private Integer contributionCount;
}
