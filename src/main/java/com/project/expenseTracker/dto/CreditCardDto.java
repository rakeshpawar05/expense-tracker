package com.project.expenseTracker.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreditCardDto {

    private Long id;

    @NotNull(message = "userId is required")
    private Long userId;

    @NotBlank(message = "Card name is required")
    @Size(min = 2, max = 100, message = "Card name must be between 2 and 100 characters")
    private String name;

    @Size(max = 100, message = "Bank name must be at most 100 characters")
    private String bankName;

    @Pattern(regexp = "^$|^[0-9]{4}$", message = "Last 4 digits must be exactly 4 numbers")
    private String last4Digits;

    @Min(value = 1, message = "Credit limit must be positive")
    private Integer creditLimit;

    @Min(value = 1, message = "Billing cycle day must be between 1 and 31")
    @Max(value = 31, message = "Billing cycle day must be between 1 and 31")
    @Builder.Default
    private Integer billingCycleDay = 31;

    @Min(value = 1, message = "Due day must be between 1 and 31")
    @Max(value = 31, message = "Due day must be between 1 and 31")
    @Builder.Default
    private Integer dueDay = 15;

    private boolean autoSettle;
}
