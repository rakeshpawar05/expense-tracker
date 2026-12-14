package com.project.expenseTracker.repository;

import com.project.expenseTracker.entity.Subscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {
    @Query("""
    select s from Subscription s
    left join fetch s.creditCard cc
    where s.user.id = :userId
    order by s.billingDay asc
    """)
    List<Subscription> findByUserIdOrderByBillingDayAsc(Long userId);

    @Query("""
    select s from Subscription s
    join fetch s.user u
    left join fetch s.creditCard cc
    where upper(s.status) = 'ACTIVE'
    and (s.autoLog = true or s.reminderEmailEnabled = true)
    """)
    List<Subscription> findAllActiveAutomatedWithUserAndCard();

    List<Subscription> findByUserIdAndStatusOrderByBillingDayAsc(Long userId, String status);
    Optional<Subscription> findByIdAndUserId(Long id, Long userId);
    long countByUserId(Long userId);
}
