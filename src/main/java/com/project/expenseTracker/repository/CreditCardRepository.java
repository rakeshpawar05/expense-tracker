package com.project.expenseTracker.repository;

import com.project.expenseTracker.entity.CreditCard;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CreditCardRepository extends JpaRepository<CreditCard, Long> {

    List<CreditCard> findByUserIdAndArchivedFalseOrderByIdAsc(Long userId);

    Optional<CreditCard> findByNameIgnoreCaseAndUserIdAndArchivedFalse(String name, Long userId);

    List<CreditCard> findByAutoSettleTrueAndArchivedFalse();
}
