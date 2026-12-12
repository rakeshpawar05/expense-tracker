package com.project.expenseTracker.service;

import com.project.expenseTracker.dto.CategoryDto;
import com.project.expenseTracker.dto.ExpenseDto;
import com.project.expenseTracker.dto.SavingDto;
import com.project.expenseTracker.entity.Category;
import com.project.expenseTracker.entity.Expense;
import com.project.expenseTracker.entity.Month;
import com.project.expenseTracker.entity.User;
import com.project.expenseTracker.exception.ResourceNotFoundException;
import com.project.expenseTracker.repository.CategoryRepository;
import com.project.expenseTracker.repository.ExpenseRepository;
import com.project.expenseTracker.repository.SavingRepository;
import com.project.expenseTracker.repository.UserRepository;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.YearMonth;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@AllArgsConstructor
public class CategoryService {

    private CategoryRepository categoryRepository;
    private UserRepository userRepository;
    private MonthService monthService;
    private ExpenseRepository expenseRepository;
    private SavingRepository savingRepository;

    public Long createCategory(CategoryDto categoryDto){
        User user = userRepository.findById(categoryDto.getUserId()).orElseThrow(
                () -> new ResourceNotFoundException("User not found"));
        Month month = monthService.getMonthByUserIdAndYearMonth(categoryDto.getUserId(), categoryDto.getYearMonth())
                .orElseThrow(() -> new ResourceNotFoundException("Month not found"));
        Category category = mapDtoToEntity(null, categoryDto, user, month);
        return categoryRepository.save(category).getId();
    }

    public CategoryDto updateCategory(CategoryDto categoryDto, Long id){
        Category existingCategory = categoryRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Category not found")
        );
        Category category = categoryRepository.save(mapDtoToEntity(existingCategory, categoryDto, null, null));
        return mapEntityToDto(category);
    }

    public CategoryDto getCategoryById(Long id) {
        Category category = categoryRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Category not found"));
        return mapEntityToDto(category);
    }

    public List<CategoryDto> getCategoryByMonthId(Long userId, YearMonth yearMonth){
        if (yearMonth == null) {
            return Collections.emptyList();
        }
        List<Category> categories = categoryRepository.findByUserIdAndMonthYearNumAndMonthMonthNum(userId, yearMonth.getYear(), yearMonth.getMonthValue());
        if (categories.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> categoryIds = categories.stream().map(Category::getId).toList();
        Map<Long, List<Expense>> expensesByCatId = expenseRepository.findAllByCategoryIdInWithDetails(categoryIds).stream()
                .collect(Collectors.groupingBy(e -> e.getCategory().getId()));
        Map<Long, List<com.project.expenseTracker.entity.Saving>> savingsByCatId = savingRepository.findAllByCategoryIdInWithDetails(categoryIds).stream()
                .collect(Collectors.groupingBy(s -> s.getCategory().getId()));

        return categories.stream().map(category -> {
            Long monthId = category.getMonth().getId();
            List<ExpenseDto> catExpenses = expensesByCatId.getOrDefault(category.getId(), Collections.emptyList()).stream()
                    .filter(e -> e.getMonth() != null && monthId.equals(e.getMonth().getId()))
                    .map(ExpenseService::mapEntityToDTo)
                    .toList();
            List<SavingDto> catSavings = savingsByCatId.getOrDefault(category.getId(), Collections.emptyList()).stream()
                    .filter(s -> s.getMonth() != null && monthId.equals(s.getMonth().getId()))
                    .map(SavingService::mapEntityToDTo)
                    .toList();

            return CategoryDto.builder()
                    .id(category.getId())
                    .name(category.getName())
                    .monthName(category.getMonth().getName() + "," + category.getMonth().getYear())
                    .yearMonth(category.getMonth().getYearNum() != null && category.getMonth().getMonthNum() != null
                            ? YearMonth.of(category.getMonth().getYearNum(), category.getMonth().getMonthNum())
                            : null)
                    .userId(category.getUser().getId())
                    .expenses(catExpenses)
                    .savings(catSavings)
                    .build();
        }).toList();
    }

    public int getAmountById(Long id) {
        List<Expense> expenses = expenseRepository.findByCategoryId(id);
        return  expenses.stream().mapToInt(Expense::getAmount).sum();
    }

    public Long deleteCategoryById(Long id){
        List<Expense> expenses = expenseRepository.findByCategoryId(id);
        expenses.forEach(expense -> {
            expense.setCategory(null);
            expenseRepository.save(expense);
        });
        categoryRepository.deleteById(id);
        return id;
    }

    private Category mapDtoToEntity(Category existingCategory, CategoryDto categoryDto, User user, Month month){
        if(existingCategory != null){
            existingCategory.setName(categoryDto.getName());
            return existingCategory;
        }
        return Category.builder()
                .name(categoryDto.getName())
                .user(user)
                .month(month)
                .build();
    }

    public static CategoryDto mapEntityToDto(Category category){
        return CategoryDto.builder()
                .id(category.getId())
                .name(category.getName())
                .monthName(category.getMonth().getName() + "," + category.getMonth().getYear())
                .yearMonth(category.getMonth().getYearNum() != null && category.getMonth().getMonthNum() != null
                        ? YearMonth.of(category.getMonth().getYearNum(), category.getMonth().getMonthNum())
                        : null)
                .userId(category.getUser().getId())
                .expenses(category.getExpenses() != null
                        ? category.getExpenses().stream()
                                .filter(expense -> expense.getMonth() == category.getMonth())
                                .map(ExpenseService::mapEntityToDTo).toList()
                        : Collections.emptyList())
                .savings(category.getSavings() != null
                        ? category.getSavings().stream()
                                .filter(saving -> saving.getMonth() == category.getMonth())
                                .map(SavingService::mapEntityToDTo).toList()
                        : Collections.emptyList())
                .build();
    }

}
