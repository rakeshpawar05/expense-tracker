package com.project.expenseTracker.dto;

import com.project.expenseTracker.enums.BillAdjustmentType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RecordCardPaymentRequest {

    @NotNull(message = "Payment amount is required")
    @Min(value = 0, message = "Payment amount must be 0 or greater")
    private Integer amountPaid;

    @NotBlank(message = "Payment date is required")
    private String paymentDate;

    /**
     * Positive = extra charge added to statement (EMI / Interest / Annual Fee),
     * Negative = cashback / reward credit / fee waiver reducing cash needed.
     */
    private Integer adjustmentAmount;

    private BillAdjustmentType adjustmentType;

    private String adjustmentDescription;

    private String adjustmentCategoryName;

    private String statementCycleKey;

    private String note;
}
