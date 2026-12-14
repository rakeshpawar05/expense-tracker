package com.project.expenseTracker.dto;

import lombok.*;

import java.time.YearMonth;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MonthlyTrendDto {

    private YearMonth yearMonth;
    private String monthLabel;
    private Double income;
    private Double expenses;
    private Double savings;
    private Double cardBillsPaid;
    private Double netSurplus;
}
