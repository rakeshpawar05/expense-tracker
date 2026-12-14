package com.project.expenseTracker.dto;

import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreditCardSummaryDto {

    private Long id;
    private Long userId;
    private String name;
    private String bankName;
    private String last4Digits;
    private Integer creditLimit;
    private Integer billingCycleDay;
    private Integer dueDay;
    private boolean autoSettle;

    private Integer statementDue;
    private Integer unbilledAmount;
    private Integer totalUnpaid;
    private Double utilizationPercent;

    private String cycleKey;
    private String lastClosingDate;
    private String nextClosingDate;
    private String nextDueDate;
    private boolean dueSoon;
    private boolean overdue;
}
