package com.project.expenseTracker.dto;

import lombok.*;

import java.time.YearMonth;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreditCardPaymentDto {

    private Long id;
    private Long creditCardId;
    private String creditCardName;
    private Long monthId;
    private String monthName;
    private YearMonth yearMonth;
    private Integer amountPaid;
    private Integer statementCreditAmount;
    private String paymentDate;
    private String statementCycleKey;
    private boolean autoSettled;
    private String note;
    private Long adjustmentExpenseId;
}
