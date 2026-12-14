package com.project.expenseTracker.service;

import com.project.expenseTracker.dto.CategoryDto;
import com.project.expenseTracker.dto.ExpenseDto;
import com.project.expenseTracker.dto.SavingDto;
import com.project.expenseTracker.entity.Category;
import com.project.expenseTracker.entity.Expense;
import com.project.expenseTracker.entity.Month;
import com.project.expenseTracker.entity.User;
import com.project.expenseTracker.exception.DuplicateResourceException;
import com.project.expenseTracker.exception.ResourceNotFoundException;
import com.project.expenseTracker.repository.CategoryRepository;
import com.project.expenseTracker.repository.ExpenseRepository;
import com.project.expenseTracker.repository.SavingRepository;
import com.project.expenseTracker.repository.UserRepository;
import com.project.expenseTracker.security.SecurityUtils;
import jakarta.transaction.Transactional;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.YearMonth;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@AllArgsConstructor
public class CategoryService {

    private CategoryRepository categoryRepository;
    private UserRepository userRepository;
    private MonthService monthService;
    private ExpenseRepository expenseRepository;
    private SavingRepository savingRepository;
    private EmailService emailService;
    private SecurityUtils securityUtils;

    public Long createCategory(CategoryDto categoryDto){
        securityUtils.verifyUserAccess(categoryDto.getUserId());
        User user = userRepository.findById(categoryDto.getUserId()).orElseThrow(
                () -> new ResourceNotFoundException("User not found"));
        Month month = monthService.getMonthByUserIdAndYearMonth(categoryDto.getUserId(), categoryDto.getYearMonth())
                .orElseThrow(() -> new ResourceNotFoundException("Month not found"));
        String cleanName = categoryDto.getName().trim();
        if (categoryRepository.findByNameIgnoreCaseAndMonthIdAndUserId(cleanName, month.getId(), user.getId()).isPresent()) {
            throw new DuplicateResourceException("Category already exists for this month");
        }
        Category category = mapDtoToEntity(null, categoryDto, user, month);
        category.setName(cleanName);
        if (categoryDto.getMonthlyBudget() != null && categoryDto.getMonthlyBudget() > 0) {
            category.setMonthlyBudget(categoryDto.getMonthlyBudget());
        } else {
            category.setMonthlyBudget(null);
        }
        category.setAlertSentPct(0);
        return categoryRepository.save(category).getId();
    }

    public CategoryDto updateCategory(CategoryDto categoryDto, Long id){
        Category existingCategory = categoryRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Category not found")
        );
        securityUtils.verifyUserAccess(existingCategory.getUser().getId());
        if (categoryDto.getName() != null && !categoryDto.getName().isBlank()) {
            String cleanName = categoryDto.getName().trim();
            if (!existingCategory.getName().equalsIgnoreCase(cleanName)
                    && categoryRepository.findByNameIgnoreCaseAndMonthIdAndUserId(
                            cleanName, existingCategory.getMonth().getId(), existingCategory.getUser().getId()).isPresent()) {
                throw new DuplicateResourceException("Category already exists for this month");
            }
            existingCategory.setName(cleanName);
        }
        if (Boolean.TRUE.equals(categoryDto.getClearBudget())) {
            existingCategory.setMonthlyBudget(null);
            existingCategory.setAlertSentPct(0);
        } else if (categoryDto.getMonthlyBudget() != null) {
            Integer nextBudget = categoryDto.getMonthlyBudget() > 0 ? categoryDto.getMonthlyBudget() : null;
            if (!Objects.equals(nextBudget, existingCategory.getMonthlyBudget())) {
                existingCategory.setMonthlyBudget(nextBudget);
                existingCategory.setAlertSentPct(0);
            }
        }
        Category category = categoryRepository.save(existingCategory);
        return mapEntityToDto(category);
    }

    public void evaluateBudgetAlert(Category category) {
        if (category == null || category.getMonthlyBudget() == null || category.getMonthlyBudget() <= 0) {
            return;
        }
        List<Expense> expenses = expenseRepository.findByCategoryId(category.getId());
        int netSpent = expenses == null ? 0 : expenses.stream().mapToInt(Expense::getNetAmount).sum();
        double pct = (netSpent * 100.0) / category.getMonthlyBudget();

        int crossedThreshold = pct >= 100.0 ? 100 : (pct >= 80.0 ? 80 : 0);
        int previousThreshold = category.getAlertSentPct() != null ? category.getAlertSentPct() : 0;
        if (crossedThreshold <= previousThreshold || crossedThreshold == 0) {
            return;
        }

        User user = category.getUser();
        if (user == null || !user.isEmailVerified() || !user.isBudgetAlertsEnabled()) {
            return;
        }
        String monthLabel = MonthService.formatMonthDisplayName(category.getMonth());
        boolean sent = emailService.sendBudgetAlertEmail(
                user.getEmail(),
                user.getName(),
                category.getName(),
                monthLabel != null ? monthLabel : "this month",
                netSpent,
                category.getMonthlyBudget(),
                crossedThreshold
        );
        if (sent) {
            category.setAlertSentPct(crossedThreshold);
            categoryRepository.save(category);
        }
    }

    public CategoryDto getCategoryById(Long id) {
        Category category = categoryRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Category not found"));
        securityUtils.verifyUserAccess(category.getUser().getId());
        return mapEntityToDto(category);
    }

    public List<CategoryDto> getCategoryByMonthId(Long userId, YearMonth yearMonth){
        securityUtils.verifyUserAccess(userId);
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
            List<Expense> rawMonthExpenses = expensesByCatId.getOrDefault(category.getId(), Collections.emptyList()).stream()
                    .filter(e -> e.getMonth() != null && monthId.equals(e.getMonth().getId()))
                    .toList();
            List<ExpenseDto> catExpenses = rawMonthExpenses.stream()
                    .map(ExpenseService::mapEntityToDTo)
                    .toList();
            List<SavingDto> catSavings = savingsByCatId.getOrDefault(category.getId(), Collections.emptyList()).stream()
                    .filter(s -> s.getMonth() != null && monthId.equals(s.getMonth().getId()))
                    .map(SavingService::mapEntityToDTo)
                    .toList();

            double spentAmount = rawMonthExpenses.stream().mapToDouble(Expense::getNetAmount).sum();
            Integer budget = category.getMonthlyBudget();
            Double budgetPct = (budget != null && budget > 0)
                    ? Math.round((spentAmount * 1000.0) / budget) / 10.0
                    : null;

            return CategoryDto.builder()
                    .id(category.getId())
                    .name(category.getName())
                    .monthName(MonthService.formatMonthDisplayName(category.getMonth()))
                    .yearMonth(category.getMonth().getYearNum() != null && category.getMonth().getMonthNum() != null
                            ? YearMonth.of(category.getMonth().getYearNum(), category.getMonth().getMonthNum())
                            : null)
                    .userId(category.getUser().getId())
                    .monthlyBudget(budget)
                    .spentAmount(spentAmount)
                    .budgetPercent(budgetPct)
                    .alertSentPct(category.getAlertSentPct())
                    .expenses(catExpenses)
                    .savings(catSavings)
                    .build();
        }).toList();
    }

    public int getAmountById(Long id) {
        Category category = categoryRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Category not found"));
        securityUtils.verifyUserAccess(category.getUser().getId());
        List<Expense> expenses = expenseRepository.findByCategoryId(id);
        return expenses.stream().mapToInt(e -> e.getAmount() != null ? e.getAmount() : 0).sum();
    }

    @Transactional
    public Long deleteCategoryById(Long id){
        Category category = categoryRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Category not found"));
        securityUtils.verifyUserAccess(category.getUser().getId());
        expenseRepository.clearCategoryFromExpenses(id);
        savingRepository.clearCategoryFromSavings(id);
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
        Long monthId = category.getMonth() != null ? category.getMonth().getId() : null;
        List<Expense> scopedExpenses = category.getExpenses() != null
                ? category.getExpenses().stream()
                        .filter(expense -> expense.getMonth() != null && Objects.equals(expense.getMonth().getId(), monthId))
                        .toList()
                : Collections.emptyList();
        double spentAmount = scopedExpenses.stream().mapToDouble(Expense::getNetAmount).sum();
        Integer budget = category.getMonthlyBudget();
        Double budgetPct = (budget != null && budget > 0)
                ? Math.round((spentAmount * 1000.0) / budget) / 10.0
                : null;

        return CategoryDto.builder()
                .id(category.getId())
                .name(category.getName())
                .monthName(MonthService.formatMonthDisplayName(category.getMonth()))
                .yearMonth(category.getMonth().getYearNum() != null && category.getMonth().getMonthNum() != null
                        ? YearMonth.of(category.getMonth().getYearNum(), category.getMonth().getMonthNum())
                        : null)
                .userId(category.getUser().getId())
                .monthlyBudget(budget)
                .spentAmount(spentAmount)
                .budgetPercent(budgetPct)
                .alertSentPct(category.getAlertSentPct())
                .expenses(scopedExpenses.stream().map(ExpenseService::mapEntityToDTo).toList())
                .savings(category.getSavings() != null
                        ? category.getSavings().stream()
                                .filter(saving -> saving.getMonth() != null && Objects.equals(saving.getMonth().getId(), monthId))
                                .map(SavingService::mapEntityToDTo).toList()
                        : Collections.emptyList())
                .build();
    }

}
