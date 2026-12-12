package com.project.expenseTracker.controller;

import com.project.expenseTracker.dto.MonthDto;

import com.project.expenseTracker.service.MonthService;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.YearMonth;
import java.util.List;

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
}
