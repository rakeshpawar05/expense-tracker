package com.project.expenseTracker.repository;

import com.project.expenseTracker.entity.SavingGoal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SavingGoalRepository extends JpaRepository<SavingGoal, Long> {

    List<SavingGoal> findByUserIdOrderByIdAsc(Long userId);

    Optional<SavingGoal> findByNameIgnoreCaseAndUserId(String name, Long userId);
}
