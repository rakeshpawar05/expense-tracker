package com.project.expenseTracker.entity;

import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.*;

import java.util.List;

@Entity
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Table(uniqueConstraints = { @UniqueConstraint(name = "UniqueCategoryForMonth", columnNames = { "name", "month_id" }) })
public class Category {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(name = "monthly_budget")
    private Integer monthlyBudget;

    @Builder.Default
    @Column(name = "alert_sent_pct", nullable = false)
    private Integer alertSentPct = 0;

    @JsonManagedReference
    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @JsonManagedReference
    @ManyToOne
    @JoinColumn(name = "month_id", nullable = false)
    private Month month;

    @JsonBackReference
    @OneToMany(mappedBy = "category")
    private List<Expense> expenses;

    @JsonBackReference
    @OneToMany(mappedBy = "category")
    private List<Saving> savings;
}
