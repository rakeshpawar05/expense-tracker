package com.project.expenseTracker.entity;

import com.fasterxml.jackson.annotation.JsonManagedReference;
import com.project.expenseTracker.enums.PaymentMode;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class Expense {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String description;

    @Column(nullable = false)
    private Integer amount;

    @Column(nullable = false)
    private String date;

    @JsonManagedReference
    @ManyToOne
    @JoinColumn(name = "month_id", nullable = false)
    private Month month;

    @JsonManagedReference
    @ManyToOne
    @JoinColumn(name = "category_id")
    private Category category;

    @JsonManagedReference
    @ManyToOne
    @JoinColumn(name = "event_id")
    private Event event;

    @JsonManagedReference
    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_mode", nullable = false, length = 20)
    private PaymentMode paymentMode = PaymentMode.BANK;

    @JsonManagedReference
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "credit_card_id")
    private CreditCard creditCard;

    @Builder.Default
    @Column(name = "reimbursable_amount", nullable = false)
    private Integer reimbursableAmount = 0;

    @Builder.Default
    @Column(nullable = false)
    private boolean reimbursed = false;

    @Column(name = "reimbursed_date", length = 20)
    private String reimbursedDate;

    public int getNetAmount() {
        int gross = amount != null ? amount : 0;
        int reimb = reimbursableAmount != null ? Math.min(gross, Math.max(0, reimbursableAmount)) : 0;
        return Math.max(0, gross - reimb);
    }
}
