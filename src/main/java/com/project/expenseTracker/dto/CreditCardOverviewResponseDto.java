package com.project.expenseTracker.dto;

import lombok.*;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreditCardOverviewResponseDto {

    private List<CreditCardSummaryDto> cards;
    private Integer totalUnpaidDue;
    private Integer totalStatementDue;
    private Integer totalUnbilled;
    private Integer totalCreditLimit;
    private Double overallUtilizationPercent;
    private String nearestDueDate;
    private String nearestDueCardName;
}
