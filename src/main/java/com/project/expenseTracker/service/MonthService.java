package com.project.expenseTracker.service;

import com.project.expenseTracker.dto.MonthDto;
import com.project.expenseTracker.entity.Category;
import com.project.expenseTracker.entity.CreditCardPayment;
import com.project.expenseTracker.entity.Expense;
import com.project.expenseTracker.entity.Month;
import com.project.expenseTracker.entity.User;
import com.project.expenseTracker.enums.PaymentMode;
import com.project.expenseTracker.exception.DuplicateResourceException;
import com.project.expenseTracker.exception.InvalidRequestException;
import com.project.expenseTracker.exception.ResourceNotFoundException;
import com.project.expenseTracker.repository.CategoryRepository;
import com.project.expenseTracker.repository.CreditCardPaymentRepository;
import com.project.expenseTracker.repository.ExpenseRepository;
import com.project.expenseTracker.repository.MonthRepository;
import com.project.expenseTracker.repository.SavingRepository;
import com.project.expenseTracker.repository.UserRepository;
import com.project.expenseTracker.security.SecurityUtils;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import java.time.YearMonth;

@Service
@RequiredArgsConstructor
public class MonthService {

    private final List<String> monthList = Arrays.asList("January", "February", "March", "April",
            "May", "June", "July", "August", "September",
            "October", "November", "December");

    private final MonthRepository monthRepository;
    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final ExpenseRepository expenseRepository;
    private final SavingRepository savingRepository;
    private final CreditCardPaymentRepository creditCardPaymentRepository;
    private final SecurityUtils securityUtils;

    public Long createMonth(MonthDto monthDto){
        securityUtils.verifyUserAccess(monthDto.getUserId());
        User user = userRepository.findById(monthDto.getUserId()).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        
        int monthNum = monthDto.getYearMonth() != null ? monthDto.getYearMonth().getMonthValue()
                : (monthDto.getName() != null ? java.time.Month.valueOf(getMonthName(monthDto.getName()).toUpperCase()).getValue() : java.time.LocalDate.now().getMonthValue());
        int yearNum = monthDto.getYearMonth() != null ? monthDto.getYearMonth().getYear()
                : (monthDto.getName() != null && monthDto.getName().contains(",") ? Integer.parseInt(monthDto.getName().split(",")[1]) : java.time.LocalDate.now().getYear());

        Optional<Month> existingMonth = monthRepository.findByMonthNumAndYearNumAndUserId(monthNum, yearNum, user.getId());
        if(existingMonth.isPresent()){
            throw new DuplicateResourceException("Month already exist");
        }
        Month month = mapDtoToEntity(null, monthDto, user);
        Month saved = monthRepository.save(month);
        if (Boolean.TRUE.equals(monthDto.getCopyPreviousCategories())) {
            copyPreviousMonthCategoriesAndBudgets(user, saved);
        }
        return saved.getId();
    }

    public static String getMonthName(String name) {
        return name != null ? name.split(",")[0] : null;
    }

    public MonthDto updateMonth(long monthId, MonthDto monthDto){
        Month existingMonth = monthRepository.findById(monthId)
                .orElseThrow(() -> new ResourceNotFoundException("Month not found"));
        securityUtils.verifyUserAccess(existingMonth.getUser().getId());
        if (monthDto.getUserId() != null && !existingMonth.getUser().getId().equals(monthDto.getUserId())) {
            throw new InvalidRequestException("Month doesn't belong to user");
        }
        Month month = monthRepository.save(mapDtoToEntity(existingMonth, monthDto, null));
        return mapEntityToDto(month);
    }

    public MonthDto getMonthById(Long id){
        Month month = monthRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Month not found"));
        securityUtils.verifyUserAccess(month.getUser().getId());
        return mapEntityToDto(month);
    }

    public List<MonthDto> getMonths(Long userId, YearMonth yearMonth){
        securityUtils.verifyUserAccess(userId);
        List<Month> months = monthRepository.findByFilters(userId, yearMonth != null ? yearMonth.getMonthValue() : null,
                yearMonth != null ? yearMonth.getYear() : null);
        if (months.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> monthIds = months.stream().map(Month::getId).toList();
        Map<Long, List<com.project.expenseTracker.dto.ExpenseDto>> expensesByMonthId =
                expenseRepository.findAllByMonthIdInWithDetails(monthIds).stream()
                        .collect(Collectors.groupingBy(
                                e -> e.getMonth().getId(),
                                Collectors.mapping(ExpenseService::mapEntityToDTo, Collectors.toList())
                        ));

        Map<Long, Double> cardBillsPaidByMonthId =
                creditCardPaymentRepository.findByUserIdAndMonthIdIn(userId, monthIds).stream()
                        .collect(Collectors.groupingBy(
                                p -> p.getMonth().getId(),
                                Collectors.summingDouble(p -> p.getAmountPaid() != null ? p.getAmountPaid() : 0.0)
                        ));

        return months.stream()
                .map(month -> mapEntityToSummaryDto(
                        month,
                        expensesByMonthId.getOrDefault(month.getId(), Collections.emptyList()),
                        cardBillsPaidByMonthId.getOrDefault(month.getId(), 0.0)
                ))
                .toList();
    }

    @Transactional
    public Long deleteMonthById(Long id){
        Month month = monthRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Month not found"));
        securityUtils.verifyUserAccess(month.getUser().getId());
        creditCardPaymentRepository.deleteByMonthId(id);
        expenseRepository.deleteByMonthId(id);
        savingRepository.deleteByMonthId(id);
        categoryRepository.deleteByMonthId(id);
        monthRepository.deleteById(id);
        return id;
    }

    public static String formatMonthTitleCase(java.time.Month month) {
        if (month == null) return null;
        String raw = month.name();
        return raw.substring(0, 1).toUpperCase() + raw.substring(1).toLowerCase();
    }

    public static String formatMonthDisplayName(Month month) {
        if (month == null) return null;
        String displayName = month.getName();
        if ((displayName == null || displayName.isBlank() || displayName.matches("\\d{4}-\\d{2}"))
                && month.getMonthNum() != null) {
            displayName = formatMonthTitleCase(java.time.Month.of(month.getMonthNum()));
        }
        return displayName + (month.getYear() != null ? "," + month.getYear() : "");
    }

    private Month mapDtoToEntity(Month existingMonth, MonthDto monthDto, User user){
        String rawName = monthDto.getName() != null ? getMonthName(monthDto.getName()) : null;
        if (monthDto.getYearMonth() != null && (rawName == null || rawName.isBlank() || rawName.matches("\\d{4}-\\d{2}"))) {
            rawName = formatMonthTitleCase(monthDto.getYearMonth().getMonth());
        } else if (rawName == null && monthDto.getYearMonth() != null) {
            rawName = formatMonthTitleCase(monthDto.getYearMonth().getMonth());
        }
        String name = rawName;
        int year = monthDto.getYearMonth() != null ? monthDto.getYearMonth().getYear()
                : (monthDto.getName() != null && monthDto.getName().contains(",") ? Integer.parseInt(monthDto.getName().split(",")[1]) : java.time.LocalDate.now().getYear());
        int yearNum = monthDto.getYearMonth() != null ? monthDto.getYearMonth().getYear() : year;
        int monthNum = monthDto.getYearMonth() != null ? monthDto.getYearMonth().getMonthValue()
                : (name != null ? java.time.Month.valueOf(name.toUpperCase()).getValue() : java.time.LocalDate.now().getMonthValue());

        if(existingMonth != null){
            existingMonth.setName(name);
            existingMonth.setYear(year);
            existingMonth.setYearNum(yearNum);
            existingMonth.setMonthNum(monthNum);
            existingMonth.setEarning(monthDto.getEarning());
            return existingMonth;
        } else {
            return Month.builder()
                    .name(name)
                    .year(year)
                    .yearNum(yearNum)
                    .monthNum(monthNum)
                    .earning(monthDto.getEarning())
                    .user(user)
                    .build();
        }
    }

    private static MonthDto mapEntityToSummaryDto(Month month, List<com.project.expenseTracker.dto.ExpenseDto> expenses, double cardBillsPaid) {
        double bankExpenses = expenses.stream()
                .filter(e -> e.getPaymentMode() != PaymentMode.CREDIT_CARD)
                .mapToDouble(e -> e.getAmount() != null ? e.getAmount() : 0.0)
                .sum();
        double cardExpenses = expenses.stream()
                .filter(e -> e.getPaymentMode() == PaymentMode.CREDIT_CARD)
                .mapToDouble(e -> e.getAmount() != null ? e.getAmount() : 0.0)
                .sum();
        double earning = month.getEarning() != null ? month.getEarning() : 0.0;

        return MonthDto.builder()
                .id(month.getId())
                .name(formatMonthDisplayName(month))
                .yearMonth(month.getYearNum() != null && month.getMonthNum() != null
                        ? YearMonth.of(month.getYearNum(), month.getMonthNum())
                        : null)
                .earning(month.getEarning())
                .userId(month.getUser().getId())
                .categories(Collections.emptyList())
                .expenses(expenses)
                .savings(Collections.emptyList())
                .bankExpenseTotal(bankExpenses)
                .creditCardExpenseTotal(cardExpenses)
                .cardBillsPaidTotal(cardBillsPaid)
                .cashFlowBalance(earning - bankExpenses - cardBillsPaid)
                .build();
    }

    public static MonthDto mapEntityToDto(Month month){
        return MonthDto.builder()
                .id(month.getId())
                .name(formatMonthDisplayName(month))
                .yearMonth(month.getYearNum() != null && month.getMonthNum() != null
                        ? YearMonth.of(month.getYearNum(), month.getMonthNum())
                        : null)
                .earning(month.getEarning())
                .userId(month.getUser().getId())
                .categories(month.getCategories() != null
                        ? month.getCategories().stream().map(CategoryService::mapEntityToDto).toList()
                        : Collections.emptyList())
                .expenses(month.getExpenses() != null
                        ? month.getExpenses().stream().map(ExpenseService::mapEntityToDTo).toList()
                        : Collections.emptyList())
                .savings(month.getSavings() != null
                        ? month.getSavings().stream().map(SavingService::mapEntityToDTo).toList()
                        : Collections.emptyList())
                .build();
    }

    public List<String> getMonthNamesByUserId(Long userId) {
        securityUtils.verifyUserAccess(userId);
        List<Month> months = monthRepository.findByUserId(userId);
        return months.stream()
                .filter(month -> month.getYearNum() != null && month.getMonthNum() != null)
                .map(month -> YearMonth.of(month.getYearNum(), month.getMonthNum()).toString())
                .toList();
    }

    public Optional<Month> getMonthByUserIdAndYearMonth(Long userId, YearMonth yearMonth){
        if (yearMonth == null) {
            return Optional.empty();
        }
        return monthRepository.findByMonthNumAndYearNumAndUserId(yearMonth.getMonthValue(), yearMonth.getYear(), userId);
    }

    public Month getOrCreateMonthEntity(User user, YearMonth yearMonth) {
        YearMonth target = yearMonth != null ? yearMonth : YearMonth.now();
        return monthRepository.findByMonthNumAndYearNumAndUserId(target.getMonthValue(), target.getYear(), user.getId())
                .orElseGet(() -> {
                    Month created = monthRepository.save(Month.builder()
                            .name(formatMonthTitleCase(target.getMonth()))
                            .year(target.getYear())
                            .yearNum(target.getYear())
                            .monthNum(target.getMonthValue())
                            .earning(0.0)
                            .user(user)
                            .build());
                    copyPreviousMonthCategoriesAndBudgets(user, created);
                    return created;
                });
    }

    @Transactional
    public int copyCategoriesFromPreviousMonth(Long monthId) {
        Month target = monthRepository.findById(monthId)
                .orElseThrow(() -> new ResourceNotFoundException("Month not found"));
        securityUtils.verifyUserAccess(target.getUser().getId());
        return copyPreviousMonthCategoriesAndBudgets(target.getUser(), target);
    }

    @Transactional
    public int copyCategoriesFromPreviousMonthForYearMonth(Long userId, YearMonth yearMonth) {
        securityUtils.verifyUserAccess(userId);
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        Month target = getOrCreateMonthEntity(user, yearMonth);
        return copyPreviousMonthCategoriesAndBudgets(user, target);
    }

    public int copyPreviousMonthCategoriesAndBudgets(User user, Month targetMonth) {
        if (user == null || targetMonth == null || targetMonth.getYearNum() == null || targetMonth.getMonthNum() == null) {
            return 0;
        }
        YearMonth targetYm = YearMonth.of(targetMonth.getYearNum(), targetMonth.getMonthNum());
        List<Month> allMonths = monthRepository.findByUserId(user.getId());
        if (allMonths == null || allMonths.isEmpty()) {
            return 0;
        }

        Optional<Month> prevMonthOpt = allMonths.stream()
                .filter(m -> m.getId() != null && !m.getId().equals(targetMonth.getId()))
                .filter(m -> m.getYearNum() != null && m.getMonthNum() != null)
                .filter(m -> YearMonth.of(m.getYearNum(), m.getMonthNum()).isBefore(targetYm))
                .max(java.util.Comparator.comparing(m -> YearMonth.of(m.getYearNum(), m.getMonthNum())));

        if (prevMonthOpt.isEmpty()) {
            return 0;
        }

        List<Category> prevCategories = categoryRepository.findByMonthId(prevMonthOpt.get().getId());
        if (prevCategories == null || prevCategories.isEmpty()) {
            return 0;
        }

        List<Category> existingTargetCategories = categoryRepository.findByMonthId(targetMonth.getId());
        java.util.Set<String> existingNames = existingTargetCategories == null ? java.util.Set.of()
                : existingTargetCategories.stream()
                        .map(c -> c.getName().trim().toLowerCase())
                        .collect(Collectors.toSet());

        List<Category> toInsert = prevCategories.stream()
                .filter(c -> c.getName() != null && !existingNames.contains(c.getName().trim().toLowerCase()))
                .map(c -> Category.builder()
                        .name(c.getName().trim())
                        .monthlyBudget(c.getMonthlyBudget())
                        .alertSentPct(0)
                        .month(targetMonth)
                        .user(user)
                        .build())
                .toList();

        if (toInsert.isEmpty()) {
            return 0;
        }
        categoryRepository.saveAll(toInsert);
        return toInsert.size();
    }

}
