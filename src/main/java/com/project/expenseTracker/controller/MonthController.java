package com.project.expenseTracker.controller;

import com.project.expenseTracker.dto.MonthDto;

import com.project.expenseTracker.service.MonthService;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/months")
@AllArgsConstructor
public class MonthController {

    private MonthService monthService;

    @GetMapping("/{id}")
    public MonthDto getMonthById(@PathVariable("id") Long id){
        return monthService.getMonthById(id);
    }

    @GetMapping
    public List<MonthDto> getMonths(@RequestParam("userId") Long userId,
                                    @RequestParam(name = "yearMonth", required = false)YearMonth yearMonth){
        return monthService.getMonths(userId, yearMonth);
    }

    @PostMapping
    public long createMonth(@Valid @RequestBody MonthDto monthDto){
        return monthService.createMonth(monthDto);
    }

    @PutMapping("/{id}")
    public MonthDto updateMonth(@Valid @RequestBody MonthDto monthDto, @PathVariable("id") Long id){
        return monthService.updateMonth(id, monthDto);
    }

    @GetMapping("/getNames")
    public List<String> getMonthNamesByUserId(@RequestParam("userId") Long userId){
       return monthService.getMonthNamesByUserId(userId);
    }

    @DeleteMapping("/{id}")
    public Long deleteMonth(@PathVariable("id") Long id){
        return monthService.deleteMonthById(id);
    }

    @PostMapping("/{id}/copy-categories")
    public ResponseEntity<Map<String, Object>> copyCategoriesFromPreviousMonth(@PathVariable("id") Long id) {
        int copied = monthService.copyCategoriesFromPreviousMonth(id);
        return ResponseEntity.ok(Map.of(
                "copiedCount", copied,
                "message", copied > 0
                        ? "Copied " + copied + " categories and budgets from previous month"
                        : "All categories from previous month already exist or no prior month found"
        ));
    }

    @PostMapping("/copy-categories")
    public ResponseEntity<Map<String, Object>> copyCategoriesForYearMonth(
            @RequestParam("userId") Long userId,
            @RequestParam("yearMonth") YearMonth yearMonth) {
        int copied = monthService.copyCategoriesFromPreviousMonthForYearMonth(userId, yearMonth);
        return ResponseEntity.ok(Map.of(
                "copiedCount", copied,
                "message", copied > 0
                        ? "Copied " + copied + " categories and budgets from previous month"
                        : "All categories from previous month already exist or no prior month found"
        ));
    }
}
