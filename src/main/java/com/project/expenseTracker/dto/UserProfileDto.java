package com.project.expenseTracker.dto;

import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class UserProfileDto {

    private Long userId;
    private String name;
    private String email;
    private boolean emailVerified;
    private boolean budgetAlertsEnabled;
    private boolean subscriptionRemindersEnabled;
    private long totalMonths;
    private long totalExpenses;
    private long totalSubscriptions;
}
