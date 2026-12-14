package com.project.expenseTracker.repository;

import com.project.expenseTracker.entity.CreditCardPayment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CreditCardPaymentRepository extends JpaRepository<CreditCardPayment, Long> {

    @Query("""
    select p from CreditCardPayment p
    join fetch p.creditCard c
    join fetch p.month m
    where p.user.id = :userId
    order by p.paymentDate desc, p.id desc
    """)
    List<CreditCardPayment> findAllByUserIdWithDetails(Long userId);

    @Query("""
    select p from CreditCardPayment p
    join fetch p.creditCard c
    join fetch p.month m
    where p.creditCard.id = :creditCardId
    order by p.paymentDate desc, p.id desc
    """)
    List<CreditCardPayment> findAllByCreditCardIdWithDetails(Long creditCardId);

    List<CreditCardPayment> findByUserIdAndMonthId(Long userId, Long monthId);

    List<CreditCardPayment> findByUserIdAndMonthIdIn(Long userId, List<Long> monthIds);

    boolean existsByCreditCardIdAndStatementCycleKey(Long creditCardId, String statementCycleKey);

    long countByCreditCardId(Long creditCardId);

    void deleteByMonthId(Long monthId);
}
