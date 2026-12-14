package com.project.expenseTracker.dto;

import com.project.expenseTracker.enums.PaymentMode;
import lombok.*;

import java.time.YearMonth;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class ExpenseFeedDto {

    private Long id;
    
    private String description;
    
    private Integer amount;
    
    private String date;
    
    private String monthName;
    private YearMonth yearMonth;
    
    private String categoryName;
    
    private String eventName;

    private PaymentMode paymentMode;

    private Long creditCardId;

    private String creditCardName;

    private Integer reimbursableAmount;

    private Boolean reimbursed;

    private String reimbursedDate;

    private Integer netAmount;

}

