package com.project.expenseTracker.service;

import com.project.expenseTracker.dto.SavingGoalDto;
import com.project.expenseTracker.entity.Saving;
import com.project.expenseTracker.entity.SavingGoal;
import com.project.expenseTracker.entity.User;
import com.project.expenseTracker.exception.DuplicateResourceException;
import com.project.expenseTracker.exception.ResourceNotFoundException;
import com.project.expenseTracker.repository.SavingGoalRepository;
import com.project.expenseTracker.repository.SavingRepository;
import com.project.expenseTracker.repository.UserRepository;
import com.project.expenseTracker.security.SecurityUtils;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SavingGoalService {

    private final SavingGoalRepository savingGoalRepository;
    private final SavingRepository savingRepository;
    private final UserRepository userRepository;
    private final SecurityUtils securityUtils;

    public List<SavingGoalDto> getGoals(Long userId) {
        securityUtils.verifyUserAccess(userId);
        List<SavingGoal> goals = savingGoalRepository.findByUserIdOrderByIdAsc(userId);
        if (goals.isEmpty()) {
            return Collections.emptyList();
        }

        Map<Long, List<Saving>> contributionsByGoal = savingRepository.findAllByUserIdWithGoal(userId)
                .stream()
                .filter(s -> s.getSavingGoal() != null)
                .collect(Collectors.groupingBy(s -> s.getSavingGoal().getId()));

        return goals.stream()
                .map(goal -> mapToDto(goal, contributionsByGoal.getOrDefault(goal.getId(), Collections.emptyList())))
                .toList();
    }

    @Transactional
    public SavingGoalDto createGoal(SavingGoalDto dto) {
        securityUtils.verifyUserAccess(dto.getUserId());
        User user = userRepository.findById(dto.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        String cleanName = dto.getName().trim();
        if (savingGoalRepository.findByNameIgnoreCaseAndUserId(cleanName, user.getId()).isPresent()) {
            throw new DuplicateResourceException("A savings goal with this name already exists");
        }

        SavingGoal saved = savingGoalRepository.save(SavingGoal.builder()
                .name(cleanName)
                .targetAmount(dto.getTargetAmount())
                .targetDate(dto.getTargetDate() != null && !dto.getTargetDate().isBlank() ? dto.getTargetDate().trim() : null)
                .notes(dto.getNotes() != null && !dto.getNotes().isBlank() ? dto.getNotes().trim() : null)
                .createdAt(LocalDateTime.now())
                .user(user)
                .build());

        return mapToDto(saved, Collections.emptyList());
    }

    @Transactional
    public SavingGoalDto updateGoal(Long goalId, SavingGoalDto dto) {
        SavingGoal goal = savingGoalRepository.findById(goalId)
                .orElseThrow(() -> new ResourceNotFoundException("Savings goal not found"));
        securityUtils.verifyUserAccess(goal.getUser().getId());

        String cleanName = dto.getName().trim();
        Optional<SavingGoal> dup = savingGoalRepository.findByNameIgnoreCaseAndUserId(cleanName, goal.getUser().getId());
        if (dup.isPresent() && !dup.get().getId().equals(goalId)) {
            throw new DuplicateResourceException("A savings goal with this name already exists");
        }

        goal.setName(cleanName);
        goal.setTargetAmount(dto.getTargetAmount());
        goal.setTargetDate(dto.getTargetDate() != null && !dto.getTargetDate().isBlank() ? dto.getTargetDate().trim() : null);
        goal.setNotes(dto.getNotes() != null && !dto.getNotes().isBlank() ? dto.getNotes().trim() : null);
        SavingGoal saved = savingGoalRepository.save(goal);

        List<Saving> contributions = savingRepository.findAllByUserIdWithGoal(goal.getUser().getId())
                .stream()
                .filter(s -> s.getSavingGoal() != null && goalId.equals(s.getSavingGoal().getId()))
                .toList();
        return mapToDto(saved, contributions);
    }

    @Transactional
    public void deleteGoal(Long goalId) {
        SavingGoal goal = savingGoalRepository.findById(goalId)
                .orElseThrow(() -> new ResourceNotFoundException("Savings goal not found"));
        securityUtils.verifyUserAccess(goal.getUser().getId());
        savingRepository.clearSavingGoalFromSavings(goalId);
        savingGoalRepository.deleteById(goalId);
    }

    private SavingGoalDto mapToDto(SavingGoal goal, List<Saving> contributions) {
        int savedAmount = contributions.stream()
                .mapToInt(s -> s.getAmount() != null ? s.getAmount() : 0)
                .sum();
        int target = goal.getTargetAmount() != null ? goal.getTargetAmount() : 0;
        int remaining = Math.max(0, target - savedAmount);
        double pct = target > 0 ? Math.min(100.0, Math.round((savedAmount * 1000.0) / target) / 10.0) : 0.0;

        return SavingGoalDto.builder()
                .id(goal.getId())
                .userId(goal.getUser().getId())
                .name(goal.getName())
                .targetAmount(target)
                .targetDate(goal.getTargetDate())
                .notes(goal.getNotes())
                .savedAmount(savedAmount)
                .remainingAmount(remaining)
                .progressPercent(pct)
                .contributionCount(contributions.size())
                .build();
    }
}
