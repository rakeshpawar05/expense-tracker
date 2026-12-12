package com.project.expenseTracker.service;

import com.project.expenseTracker.dto.CategoryDto;
import com.project.expenseTracker.dto.ExpenseDto;
import com.project.expenseTracker.dto.MonthDto;
import com.project.expenseTracker.dto.ExpenseFeedDto;
import com.project.expenseTracker.dto.ExpenseFeedResponseDto;
import com.project.expenseTracker.dto.ExpenseSearchResponseDto;
import com.project.expenseTracker.entity.*;
import com.project.expenseTracker.exception.InvalidRequestException;
import com.project.expenseTracker.exception.ResourceNotFoundException;
import com.project.expenseTracker.repository.*;
import lombok.AllArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Service
@AllArgsConstructor
public class ExpenseService {

    private final ExpenseRepository expenseRepository;
    private final MonthRepository monthRepository;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final MonthService monthService;
    private final CategoryService categoryService;
    private final EventRepository eventRepository;

    public long createExpense(ExpenseDto expenseDto) {

        User user = userRepository.findById(expenseDto.getUserId()).orElseThrow(
                () -> new ResourceNotFoundException("User not found")
        );

        YearMonth targetYearMonth = expenseDto.getYearMonth();
        if (expenseDto.getDate() != null && !expenseDto.getDate().isBlank()) {
            try {
                targetYearMonth = YearMonth.from(LocalDate.parse(expenseDto.getDate()));
            } catch (Exception ignored) {
            }
        }

        Optional<Month> monthOptional = monthService.getMonthByUserIdAndYearMonth(expenseDto.getUserId(), targetYearMonth);

        Month month;
        if (monthOptional.isEmpty()) {
            String autoMonthName = expenseDto.getMonthName();
            if ((autoMonthName == null || autoMonthName.isBlank()) && targetYearMonth != null) {
                String rawMonth = targetYearMonth.getMonth().name();
                autoMonthName = rawMonth.substring(0, 1).toUpperCase() + rawMonth.substring(1).toLowerCase() + "," + targetYearMonth.getYear();
            }
            Long monthId = monthService.createMonth(MonthDto.builder()
                    .name(autoMonthName)
                    .userId(user.getId())
                    .yearMonth(targetYearMonth)
                    .earning(0.0) // Default earning
                    .build());
            month = monthRepository.findById(monthId).orElseThrow(
                    () -> new InvalidRequestException("Couldn't create new month")
            );
        } else {
            month = monthOptional.get();
        }

        Optional<Category> category = Optional.empty();
        if (expenseDto.getCategoryName() != null && !expenseDto.getCategoryName().isEmpty()) {
            // Use case-insensitive lookup for category names
            category = categoryRepository.findByNameIgnoreCaseAndMonthIdAndUserId(expenseDto.getCategoryName(), month.getId(), user.getId());
            if(category.isEmpty()){
                Long categoryId = categoryService.createCategory(CategoryDto.builder()
                        .name(expenseDto.getCategoryName())
                        .userId(user.getId())
                        .monthName(month.getName() + "," + month.getYear())
                        .yearMonth(targetYearMonth)
                        .build());
                category = categoryRepository.findById(categoryId);
            }
        }

        // Use case-insensitive lookup for events as well
        Optional<Event> event = Optional.empty();
        if (expenseDto.getEventName() != null && !expenseDto.getEventName().isEmpty()) {
            event = eventRepository.findByNameIgnoreCase(expenseDto.getEventName());
            if (event.isEmpty()) {
                Event newEvent = eventRepository.save(Event.builder()
                        .name(expenseDto.getEventName())
                        .user(user)
                        .build());
                event = Optional.of(newEvent);
            }
        }

        Expense expense = mapDtoToEntity(null, expenseDto, month, category.orElse(null), user, event.orElse(null));
        return expenseRepository.save(expense).getId();
    }

    public ExpenseDto updateExpense(ExpenseDto expenseDto, Long expenseId){
        Expense existingExpense = expenseRepository.findById(expenseId).orElseThrow(
                () -> new ResourceNotFoundException("Expense not found"));

        if (expenseDto.getDescription() != null) {
            existingExpense.setDescription(expenseDto.getDescription());
        }
        if (expenseDto.getAmount() != null) {
            existingExpense.setAmount(expenseDto.getAmount());
        }
        if (expenseDto.getDate() != null && !expenseDto.getDate().isBlank()) {
            existingExpense.setDate(expenseDto.getDate());
            try {
                LocalDate parsedDate = LocalDate.parse(expenseDto.getDate());
                YearMonth newYm = YearMonth.from(parsedDate);
                Month currentMonth = existingExpense.getMonth();
                if (currentMonth == null || currentMonth.getYearNum() == null || currentMonth.getMonthNum() == null
                        || currentMonth.getYearNum() != newYm.getYear() || currentMonth.getMonthNum() != newYm.getMonthValue()) {
                    Optional<Month> monthOptional = monthService.getMonthByUserIdAndYearMonth(existingExpense.getUser().getId(), newYm);
                    Month targetMonth = monthOptional.orElseGet(() -> {
                        String monthName = newYm.getMonth().name().substring(0, 1).toUpperCase() +
                                newYm.getMonth().name().substring(1).toLowerCase() + "," + newYm.getYear();
                        Long mId = monthService.createMonth(MonthDto.builder()
                                .name(monthName)
                                .userId(existingExpense.getUser().getId())
                                .yearMonth(newYm)
                                .earning(0.0)
                                .build());
                        return monthRepository.findById(mId).orElse(currentMonth);
                    });
                    existingExpense.setMonth(targetMonth);
                }
            } catch (Exception ignored) {
            }
        }

        // Update category if provided
        if (expenseDto.getCategoryName() != null && !expenseDto.getCategoryName().isBlank()) {
            Month month = existingExpense.getMonth();
            Long userId = existingExpense.getUser().getId();
            Optional<Category> category = categoryRepository.findByNameIgnoreCaseAndMonthIdAndUserId(
                    expenseDto.getCategoryName(), month.getId(), userId);
            if (category.isEmpty()) {
                Long categoryId = categoryService.createCategory(CategoryDto.builder()
                        .name(expenseDto.getCategoryName())
                        .userId(userId)
                        .monthName(month.getName() + "," + month.getYear())
                        .yearMonth(month.getYearNum() != null && month.getMonthNum() != null
                                ? YearMonth.of(month.getYearNum(), month.getMonthNum())
                                : null)
                        .build());
                category = categoryRepository.findById(categoryId);
            }
            existingExpense.setCategory(category.orElse(null));
        }

        // Update event
        if (expenseDto.getEventName() != null && !expenseDto.getEventName().isBlank()) {
            Optional<Event> event = eventRepository.findByNameIgnoreCase(expenseDto.getEventName());
            if (event.isEmpty()) {
                Event newEvent = eventRepository.save(Event.builder()
                        .name(expenseDto.getEventName())
                        .user(existingExpense.getUser())
                        .build());
                event = Optional.of(newEvent);
            }
            existingExpense.setEvent(event.orElse(null));
        } else if (expenseDto.getEventName() != null && expenseDto.getEventName().isBlank()) {
            existingExpense.setEvent(null);
        }

        Expense expense = expenseRepository.save(existingExpense);
        return mapEntityToDTo(expense);
    }

    public ExpenseDto getExpenseById(Long id){
        Expense expense = expenseRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Expense not found"));
        return mapEntityToDTo(expense);
    }

    public List<ExpenseDto> getExpenses(Long userId, YearMonth yearMonth, String categoryName, String expenseName, String eventName){
        List<Expense> expenses = expenseRepository.findByFilters(userId, yearMonth == null ? null : yearMonth.getMonthValue(),
                yearMonth == null ? null : yearMonth.getYear(), categoryName, expenseName, eventName);
        return expenses.stream().map(ExpenseService::mapEntityToDTo).sorted(Comparator.comparing(ExpenseDto::getDate)).toList();
    }

    /**
     * Unified expense search endpoint with filtering, pagination, and sorting
     * 
     * @param userId User ID (required)
     * @param yearMonth Optional month filter
     * @param categoryName Optional category filter
     * @param expenseName Optional expense description search
     * @param fromDate Optional start date filter (yyyy-MM-dd)
     * @param toDate Optional end date filter (yyyy-MM-dd)
     * @param limit Page size (default 20)
     * @param cursor Optional cursor for pagination - date of last item from previous page
     * @param sortOrder Sort order: "asc" or "desc" (default "desc")
     * @return ExpenseSearchResponseDto with items, nextCursor, hasMore, and totalItems
     */
    public ExpenseSearchResponseDto searchExpenses(Long userId, YearMonth yearMonth, String categoryName,
                                                   String expenseName, String fromDate, String toDate,
                                                   Integer limit, String cursor, String sortOrder) {
        // Validate user exists
        userRepository.findById(userId).orElseThrow(
                () -> new ResourceNotFoundException("User not found")
        );

        // Set default limit
        if (limit == null || limit <= 0) {
            limit = 20;
        }

        // Validate sort order
        if (!sortOrder.equalsIgnoreCase("asc") && !sortOrder.equalsIgnoreCase("desc")) {
            sortOrder = "desc";
        }

        // Get month ID if yearMonth is provided
        Long monthId = null;
        if (yearMonth != null) {
            Optional<Month> monthOptional = monthService.getMonthByUserIdAndYearMonth(userId, yearMonth);
            if (monthOptional.isPresent()) {
                monthId = monthOptional.get().getId();
            } else {
                return ExpenseSearchResponseDto.builder()
                        .items(Collections.emptyList())
                        .nextCursor(null)
                        .hasMore(false)
                        .totalItems(0L)
                        .build();
            }
        }

        // Fetch expenses with search criteria
        List<Expense> allExpenses = expenseRepository.findSearchWithFilters(
                userId, monthId, categoryName, expenseName, fromDate, toDate
        );

        // Apply cursor-based pagination and sorting
        boolean isDescending = sortOrder.equalsIgnoreCase("desc");
        
        // Filter by cursor if provided
        List<Expense> filteredExpenses;
        if (cursor != null && !cursor.isEmpty()) {
            if (isDescending) {
                // For descending order, get expenses before the cursor date
                filteredExpenses = allExpenses.stream()
                        .filter(e -> e.getDate().compareTo(cursor) < 0)
                        .toList();
            } else {
                // For ascending order, get expenses after the cursor date
                filteredExpenses = allExpenses.stream()
                        .filter(e -> e.getDate().compareTo(cursor) > 0)
                        .toList();
            }
        } else {
            filteredExpenses = allExpenses;
        }

        // Check if there are more items
        boolean hasMore = filteredExpenses.size() > limit;
        
        // Convert to DTOs and apply limit
        List<ExpenseDto> items = filteredExpenses.stream()
                .limit(limit)
                .map(ExpenseService::mapEntityToDTo)
                .toList();

        // Calculate next cursor (date of last item if hasMore is true)
        String nextCursor = null;
        if (hasMore && !items.isEmpty()) {
            nextCursor = items.get(items.size() - 1).getDate();
        }

        // Get total count of matching items
        Long totalItems = expenseRepository.countSearchResults(userId, monthId, categoryName, expenseName, fromDate, toDate);

        return ExpenseSearchResponseDto.builder()
                .items(items)
                .nextCursor(nextCursor)
                .hasMore(hasMore)
                .totalItems(totalItems)
                .build();
    }

    public long deleteExpenseById(Long id){
        expenseRepository.deleteById(id);
        return id;
    }

    private Expense mapDtoToEntity(Expense existingExpense, ExpenseDto expenseDto, Month month, Category category, User user, Event event) {
        if(existingExpense != null){
            existingExpense.setDescription(expenseDto.getDescription());
            existingExpense.setAmount(expenseDto.getAmount());
            existingExpense.setDate(expenseDto.getDate());
            return existingExpense;
        }
        return Expense.builder()
                .amount(expenseDto.getAmount())
                .description(expenseDto.getDescription())
                .date(expenseDto.getDate())
                .month(month)
                .category(category)
                .event(event)
                .user(user)
                .build();
    }

    public static ExpenseDto mapEntityToDTo(Expense expense){
        return ExpenseDto.builder()
                .id(expense.getId())
                .amount(expense.getAmount())
                .description(expense.getDescription())
                .date(expense.getDate())
                .monthName(expense.getMonth().getName() +","+ expense.getMonth().getYear())
                .yearMonth(expense.getMonth().getYearNum() != null && expense.getMonth().getMonthNum() != null
                        ? YearMonth.of(expense.getMonth().getYearNum(), expense.getMonth().getMonthNum())
                        : null)
                .eventName(expense.getEvent() != null ? expense.getEvent().getName() : null)
                .categoryName(expense.getCategory() != null ? expense.getCategory().getName() : null)
                .userId(expense.getUser().getId())
                .build();
    }

    public List<ExpenseDto> getTop5ByMonth(Long userId, YearMonth yearMonth){
        Optional<Month> monthOpt = monthService.getMonthByUserIdAndYearMonth(userId, yearMonth);
        if (monthOpt.isEmpty()) {
            return Collections.emptyList();
        }

        Month month = monthOpt.get();
        if (month.getExpenses() == null) {
            return Collections.emptyList();
        }

        return month.getExpenses().stream()
                .sorted(Comparator.comparing(Expense::getAmount).reversed())
                .limit(5)
                .map(ExpenseService::mapEntityToDTo)
                .toList();
    }

    /**
     * Get expense feed for a user with optional month filter
     * Returns expenses sorted by date (most recent first) with limit
     * 
     * @param userId User ID
     * @param yearMonth Optional yearMonth
     * @param limit Maximum number of expenses to return (default 20)
     * @return List of expenses sorted by date descending
     */
     public List<ExpenseDto> getExpenseFeed(Long userId, YearMonth yearMonth, Integer limit){
         // Validate user exists
         userRepository.findById(userId).orElseThrow(
                 () -> new ResourceNotFoundException("User not found")
         );

         List<Expense> expenses;
         if(yearMonth != null){
             // Get expenses for specific month
             Optional<Month> monthOpt = monthService.getMonthByUserIdAndYearMonth(userId, yearMonth);
             if (monthOpt.isEmpty()) {
                 return Collections.emptyList();
             }
             Month month = monthOpt.get();
             expenses = month.getExpenses() != null ? month.getExpenses() : new java.util.ArrayList<>();
         } else {
             // Get all expenses for user
             expenses = expenseRepository.findByFilters(userId, null, null, null, null, null);
         }

        // Sort by date descending (most recent first) and apply limit
        return expenses.stream()
                .sorted(Comparator.comparing(Expense::getDate).reversed())
                .limit(limit)
                .map(ExpenseService::mapEntityToDTo)
                .toList();
    }

    /**
     * Get expense feed with cursor-based pagination for infinite scrolling
     * 
     * @param userId User ID (required)
     * @param yearMonth Optional yearMonth
     * @param cursor Optional cursor (date string) for pagination, expenses before this date
     * @param limit Number of items to return (default 20)
     * @param fromDate Optional start date filter
     * @param toDate Optional end date filter
     * @param categoryId Optional category filter
     * @param eventId Optional event filter
     * @return ExpenseFeedResponseDto with items and next cursor
     */
    public ExpenseFeedResponseDto getExpenseFeedWithCursor(Long userId, YearMonth yearMonth, String cursor,
                                                           Integer limit, String fromDate, String toDate, 
                                                           Long categoryId, Long eventId) {
        // Validate user exists
        userRepository.findById(userId).orElseThrow(
                () -> new ResourceNotFoundException("User not found")
        );

        // Set default limit
        if (limit == null || limit <= 0) {
            limit = 20;
        }

        // Get month ID if yearMonth is provided
        Long monthId = null;
        if (yearMonth != null) {
            Optional<Month> monthOpt = monthService.getMonthByUserIdAndYearMonth(userId, yearMonth);
            if (monthOpt.isEmpty()) {
                return ExpenseFeedResponseDto.builder()
                        .items(Collections.emptyList())
                        .nextCursor(null)
                        .hasMore(false)
                        .build();
            }
            monthId = monthOpt.get().getId();
        }

        // Fetch expenses with cursor pagination (limit + 1 to detect if there are more items)
        List<Expense> expenses = expenseRepository.findFeedWithCursor(
                userId, monthId, cursor, fromDate, toDate, categoryId, eventId,
                PageRequest.of(0, limit + 1)
        );

        // Check if there are more items
        boolean hasMore = expenses.size() > limit;
        
        // Convert to DTOs and apply limit
        List<ExpenseFeedDto> feedItems = expenses.stream()
                .limit(limit)
                .map(this::mapEntityToFeedDto)
                .toList();

        // Calculate next cursor (date of last item if hasMore is true)
        String nextCursor = null;
        if (hasMore && !feedItems.isEmpty()) {
            nextCursor = feedItems.get(feedItems.size() - 1).getDate();
        }

        return ExpenseFeedResponseDto.builder()
                .items(feedItems)
                .nextCursor(nextCursor)
                .hasMore(hasMore)
                .build();
    }

    /**
     * Map Expense entity to ExpenseFeedDto
     */
    private ExpenseFeedDto mapEntityToFeedDto(Expense expense) {
        return ExpenseFeedDto.builder()
                .id(expense.getId())
                .description(expense.getDescription())
                .amount(expense.getAmount())
                .date(expense.getDate())
                .monthName(expense.getMonth().getName() + "," + expense.getMonth().getYear())
                .categoryName(expense.getCategory() != null ? expense.getCategory().getName() : null)
                .eventName(expense.getEvent() != null ? expense.getEvent().getName() : null)
                .build();
    }
}
