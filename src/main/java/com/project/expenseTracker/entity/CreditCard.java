package com.project.expenseTracker.entity;

import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(name = "credit_cards")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class CreditCard {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "bank_name", length = 100)
    private String bankName;

    @Column(name = "last4_digits", length = 4)
    private String last4Digits;

    @Column(name = "credit_limit")
    private Integer creditLimit;

    @Builder.Default
    @Column(name = "billing_cycle_day", nullable = false)
    private Integer billingCycleDay = 31;

    @Builder.Default
    @Column(name = "due_day", nullable = false)
    private Integer dueDay = 15;

    @Builder.Default
    @Column(name = "auto_settle", nullable = false)
    private boolean autoSettle = false;

    @Builder.Default
    @Column(nullable = false)
    private boolean archived = false;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @JsonManagedReference
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @JsonBackReference
    @OneToMany(mappedBy = "creditCard")
    private List<Expense> expenses;

    @JsonBackReference
    @OneToMany(mappedBy = "creditCard")
    private List<CreditCardPayment> payments;
}
