package com.project.expenseTracker.dto;

import com.project.expenseTracker.enums.PaymentMode;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.time.YearMonth;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class ExpenseDto {

    private Long id;

    @NotBlank(message = "Description is required")
    private String description;

    @NotNull(message = "Amount is required")
    @Min(value = 0, message = "Amount must be greater than or equal to 0")
    private Integer amount;

    @NotNull(message = "Date is required")
    private String date;

    private String monthName;

    private YearMonth yearMonth;

//    @NotNull(message = "Category Name is required")
    private String categoryName;

    private String eventName;

    @NotNull(message = "userId is required")
    private Long userId;

    private PaymentMode paymentMode;

    private Long creditCardId;

    private String creditCardName;

    private Integer reimbursableAmount;

    private Boolean reimbursed;

    private String reimbursedDate;

    private Integer netAmount;
}
