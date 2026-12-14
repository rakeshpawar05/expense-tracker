package com.project.expenseTracker.dto;

import com.project.expenseTracker.enums.PaymentMode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ParsedExpenseDto {
    private String description;
    private Integer amount;
    private String date; // yyyy-MM-dd
    private String categoryName;
    private String eventName;
    private PaymentMode paymentMode;
    private Long creditCardId;
    private String creditCardName;
    private Double confidence;
    private String rawInput;
}
