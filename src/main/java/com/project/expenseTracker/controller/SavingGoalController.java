package com.project.expenseTracker.controller;

import com.project.expenseTracker.dto.SavingGoalDto;
import com.project.expenseTracker.service.SavingGoalService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/savings/goals")
@RequiredArgsConstructor
public class SavingGoalController {

    private final SavingGoalService savingGoalService;

    @GetMapping
    public List<SavingGoalDto> getGoals(@RequestParam("userId") Long userId) {
        return savingGoalService.getGoals(userId);
    }

    @PostMapping
    public SavingGoalDto createGoal(@Valid @RequestBody SavingGoalDto dto) {
        return savingGoalService.createGoal(dto);
    }

    @PutMapping("/{goalId}")
    public SavingGoalDto updateGoal(
            @PathVariable("goalId") Long goalId,
            @Valid @RequestBody SavingGoalDto dto) {
        return savingGoalService.updateGoal(goalId, dto);
    }

    @DeleteMapping("/{goalId}")
    public ResponseEntity<Map<String, String>> deleteGoal(@PathVariable("goalId") Long goalId) {
        savingGoalService.deleteGoal(goalId);
        return ResponseEntity.ok(Map.of("message", "Savings goal removed"));
    }
}
