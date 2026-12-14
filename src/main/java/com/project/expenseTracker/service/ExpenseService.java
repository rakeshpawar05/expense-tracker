package com.project.expenseTracker.service;

import com.project.expenseTracker.dto.CategoryDto;
import com.project.expenseTracker.dto.ExpenseDto;
import com.project.expenseTracker.dto.MonthDto;
import com.project.expenseTracker.dto.ExpenseFeedDto;
import com.project.expenseTracker.dto.ExpenseFeedResponseDto;
import com.project.expenseTracker.dto.ExpenseSearchResponseDto;
import com.project.expenseTracker.entity.*;
import com.project.expenseTracker.enums.PaymentMode;
import com.project.expenseTracker.exception.InvalidRequestException;
import com.project.expenseTracker.exception.ResourceNotFoundException;
import com.project.expenseTracker.repository.*;
import com.project.expenseTracker.security.SecurityUtils;
import jakarta.transaction.Transactional;
import lombok.AllArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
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
    private final CreditCardRepository creditCardRepository;
    private final SecurityUtils securityUtils;

    public long createExpense(ExpenseDto expenseDto) {
        securityUtils.verifyUserAccess(expenseDto.getUserId());
        User user = userRepository.findById(expenseDto.getUserId()).orElseThrow(
                () -> new ResourceNotFoundException("User not found")
        );
        return createExpenseForUser(user, expenseDto, true);
    }

    public long createExpenseForUser(User user, ExpenseDto expenseDto) {
        return createExpenseForUser(user, expenseDto, false);
    }

    private long createExpenseForUser(User user, ExpenseDto expenseDto, boolean useSecuredService) {
        YearMonth targetYearMonth = expenseDto.getYearMonth();
        if (expenseDto.getDate() != null && !expenseDto.getDate().isBlank()) {
            try {
                targetYearMonth = YearMonth.from(LocalDate.parse(expenseDto.getDate()));
            } catch (Exception ignored) {
            }
        }

        Optional<Month> monthOptional = monthService.getMonthByUserIdAndYearMonth(user.getId(), targetYearMonth);

        Month month;
        if (monthOptional.isEmpty()) {
            if (useSecuredService) {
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
                        .copyPreviousCategories(true)
                        .build());
                month = monthRepository.findById(monthId).orElseThrow(
                        () -> new InvalidRequestException("Couldn't create new month")
                );
            } else {
                month = monthService.getOrCreateMonthEntity(user, targetYearMonth);
            }
        } else {
            month = monthOptional.get();
        }

        Optional<Category> category = Optional.empty();
        if (expenseDto.getCategoryName() != null && !expenseDto.getCategoryName().isEmpty()) {
            // Use case-insensitive lookup for category names
            category = categoryRepository.findByNameIgnoreCaseAndMonthIdAndUserId(expenseDto.getCategoryName(), month.getId(), user.getId());
            if(category.isEmpty()){
                if (useSecuredService) {
                    Long categoryId = categoryService.createCategory(CategoryDto.builder()
                            .name(expenseDto.getCategoryName())
                            .userId(user.getId())
                            .monthName(month.getName() + "," + month.getYear())
                            .yearMonth(targetYearMonth)
                            .build());
                    category = categoryRepository.findById(categoryId);
                } else {
                    Category newCat = categoryRepository.save(Category.builder()
                            .name(expenseDto.getCategoryName().trim())
                            .user(user)
                            .month(month)
                            .alertSentPct(0)
                            .build());
                    category = Optional.of(newCat);
                }
            }
        }

        // Use case-insensitive lookup for events scoped by user
        Optional<Event> event = Optional.empty();
        if (expenseDto.getEventName() != null && !expenseDto.getEventName().isBlank()) {
            String cleanEvent = expenseDto.getEventName().trim();
            event = eventRepository.findByNameIgnoreCaseAndUserId(cleanEvent, user.getId());
            if (event.isEmpty()) {
                Event newEvent = eventRepository.save(Event.builder()
                        .name(cleanEvent)
                        .user(user)
                        .build());
                event = Optional.of(newEvent);
            }
        }

        CreditCard resolvedCard = resolveCreditCard(user.getId(), expenseDto.getPaymentMode(), expenseDto.getCreditCardId());
        PaymentMode resolvedMode = resolvedCard != null ? PaymentMode.CREDIT_CARD
                : (expenseDto.getPaymentMode() != null ? expenseDto.getPaymentMode() : PaymentMode.BANK);

        Expense expense = mapDtoToEntity(null, expenseDto, month, category.orElse(null), user, event.orElse(null));
        expense.setPaymentMode(resolvedMode);
        expense.setCreditCard(resolvedCard);
        applyReimbursementFields(expense, expenseDto.getReimbursableAmount(), expenseDto.getReimbursed(), expenseDto.getReimbursedDate());
        Expense saved = expenseRepository.save(expense);
        if (saved.getCategory() != null) {
            categoryService.evaluateBudgetAlert(saved.getCategory());
        }
        return saved.getId();
    }

    public ExpenseDto updateExpense(ExpenseDto expenseDto, Long expenseId){
        Expense existingExpense = expenseRepository.findById(expenseId).orElseThrow(
                () -> new ResourceNotFoundException("Expense not found"));
        securityUtils.verifyUserAccess(existingExpense.getUser().getId());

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
                                .copyPreviousCategories(true)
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

        // Update event (scoped by user)
        if (expenseDto.getEventName() != null && !expenseDto.getEventName().isBlank()) {
            String cleanEvent = expenseDto.getEventName().trim();
            Optional<Event> event = eventRepository.findByNameIgnoreCaseAndUserId(
                    cleanEvent, existingExpense.getUser().getId());
            if (event.isEmpty()) {
                Event newEvent = eventRepository.save(Event.builder()
                        .name(cleanEvent)
                        .user(existingExpense.getUser())
                        .build());
                event = Optional.of(newEvent);
            }
            existingExpense.setEvent(event.orElse(null));
        } else if (expenseDto.getEventName() != null && expenseDto.getEventName().isBlank()) {
            existingExpense.setEvent(null);
        }

        if (expenseDto.getPaymentMode() != null || expenseDto.getCreditCardId() != null) {
            CreditCard resolvedCard = resolveCreditCard(
                    existingExpense.getUser().getId(),
                    expenseDto.getPaymentMode(),
                    expenseDto.getCreditCardId()
            );
            PaymentMode resolvedMode = resolvedCard != null ? PaymentMode.CREDIT_CARD
                    : (expenseDto.getPaymentMode() != null ? expenseDto.getPaymentMode() : PaymentMode.BANK);
            existingExpense.setPaymentMode(resolvedMode);
            existingExpense.setCreditCard(resolvedCard);
        }

        if (expenseDto.getReimbursableAmount() != null || expenseDto.getReimbursed() != null) {
            applyReimbursementFields(
                    existingExpense,
                    expenseDto.getReimbursableAmount() != null ? expenseDto.getReimbursableAmount() : existingExpense.getReimbursableAmount(),
                    expenseDto.getReimbursed() != null ? expenseDto.getReimbursed() : existingExpense.isReimbursed(),
                    expenseDto.getReimbursedDate() != null ? expenseDto.getReimbursedDate() : existingExpense.getReimbursedDate()
            );
        } else if (existingExpense.getReimbursableAmount() != null
                && existingExpense.getAmount() != null
                && existingExpense.getReimbursableAmount() > existingExpense.getAmount()) {
            existingExpense.setReimbursableAmount(existingExpense.getAmount());
        }

        Expense expense = expenseRepository.save(existingExpense);
        if (expense.getCategory() != null) {
            categoryService.evaluateBudgetAlert(expense.getCategory());
        }
        return mapEntityToDTo(expense);
    }

    @Transactional
    public ExpenseDto toggleReimbursementSettled(Long id) {
        Expense expense = expenseRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));
        securityUtils.verifyUserAccess(expense.getUser().getId());

        int reimb = expense.getReimbursableAmount() != null ? expense.getReimbursableAmount() : 0;
        if (reimb <= 0) {
            throw new InvalidRequestException("This expense has no reimbursable split amount to settle");
        }
        boolean nextState = !expense.isReimbursed();
        expense.setReimbursed(nextState);
        expense.setReimbursedDate(nextState ? LocalDate.now().toString() : null);
        return mapEntityToDTo(expenseRepository.save(expense));
    }

    @Transactional
    public Map<String, Object> createExpensesBulk(List<ExpenseDto> expenseDtos) {
        if (expenseDtos == null || expenseDtos.isEmpty()) {
            throw new InvalidRequestException("No expenses provided to import");
        }
        if (expenseDtos.size() > 500) {
            throw new InvalidRequestException("Cannot import more than 500 transactions in one batch");
        }
        List<Long> createdIds = new ArrayList<>();
        for (ExpenseDto dto : expenseDtos) {
            createdIds.add(createExpense(dto));
        }
        return Map.of(
                "importedCount", createdIds.size(),
                "ids", createdIds
        );
    }

    private void applyReimbursementFields(Expense expense, Integer reimbursableAmount, Boolean reimbursed, String reimbursedDate) {
        int gross = expense.getAmount() != null ? expense.getAmount() : 0;
        int cleanReimb = reimbursableAmount != null ? Math.max(0, reimbursableAmount) : 0;
        if (cleanReimb > gross) {
            throw new InvalidRequestException("Reimbursable split amount cannot exceed total paid amount");
        }
        expense.setReimbursableAmount(cleanReimb);
        if (cleanReimb == 0) {
            expense.setReimbursed(false);
            expense.setReimbursedDate(null);
        } else {
            boolean isSettled = Boolean.TRUE.equals(reimbursed);
            expense.setReimbursed(isSettled);
            expense.setReimbursedDate(isSettled
                    ? (reimbursedDate != null && !reimbursedDate.isBlank() ? reimbursedDate : LocalDate.now().toString())
                    : null);
        }
    }

    private CreditCard resolveCreditCard(Long userId, PaymentMode paymentMode, Long creditCardId) {
        if (paymentMode == PaymentMode.BANK) {
            return null;
        }
        if (creditCardId == null) {
            if (paymentMode == PaymentMode.CREDIT_CARD) {
                throw new InvalidRequestException("Please select a credit card");
            }
            return null;
        }
        CreditCard card = creditCardRepository.findById(creditCardId)
                .orElseThrow(() -> new ResourceNotFoundException("Credit card not found"));
        if (!card.getUser().getId().equals(userId)) {
            throw new InvalidRequestException("Credit card does not belong to user");
        }
        if (card.isArchived()) {
            throw new InvalidRequestException("Cannot link expense to an archived credit card");
        }
        return card;
    }

    public ExpenseDto getExpenseById(Long id){
        Expense expense = expenseRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Expense not found"));
        securityUtils.verifyUserAccess(expense.getUser().getId());
        return mapEntityToDTo(expense);
    }

    public List<ExpenseDto> getExpenses(Long userId, YearMonth yearMonth, String categoryName, String expenseName, String eventName){
        securityUtils.verifyUserAccess(userId);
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
        securityUtils.verifyUserAccess(userId);
        // Validate user exists
        userRepository.findById(userId).orElseThrow(
                () -> new ResourceNotFoundException("User not found")
        );

        // Set default limit
        if (limit == null || limit <= 0) {
            limit = 20;
        }

        // Validate sort order
        if (sortOrder == null || (!sortOrder.equalsIgnoreCase("asc") && !sortOrder.equalsIgnoreCase("desc"))) {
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

        boolean isDescending = sortOrder.equalsIgnoreCase("desc");
        Comparator<Expense> comparator = Comparator.comparing(Expense::getDate, Comparator.nullsLast(String::compareTo))
                .thenComparing(Expense::getId, Comparator.nullsLast(Long::compareTo));
        if (isDescending) {
            comparator = comparator.reversed();
        }
        List<Expense> sortedExpenses = allExpenses.stream().sorted(comparator).toList();

        // Filter by composite (date|id) or plain date cursor if provided
        String[] parsedCursor = parseCursor(cursor);
        String cursorDate = parsedCursor[0];
        Long cursorId = parsedCursor[1] != null ? Long.parseLong(parsedCursor[1]) : null;

        List<Expense> filteredExpenses;
        if (cursorDate != null && !cursorDate.isEmpty()) {
            filteredExpenses = sortedExpenses.stream()
                    .filter(e -> {
                        int dateCmp = e.getDate().compareTo(cursorDate);
                        if (isDescending) {
                            return dateCmp < 0 || (cursorId != null && dateCmp == 0 && e.getId() < cursorId);
                        } else {
                            return dateCmp > 0 || (cursorId != null && dateCmp == 0 && e.getId() > cursorId);
                        }
                    })
                    .toList();
        } else {
            filteredExpenses = sortedExpenses;
        }

        // Check if there are more items
        boolean hasMore = filteredExpenses.size() > limit;

        // Convert to DTOs and apply limit
        List<ExpenseDto> items = filteredExpenses.stream()
                .limit(limit)
                .map(ExpenseService::mapEntityToDTo)
                .toList();

        // Calculate composite next cursor (date|id) so same-date items are never skipped
        String nextCursor = null;
        if (hasMore && !items.isEmpty()) {
            ExpenseDto lastItem = items.get(items.size() - 1);
            nextCursor = lastItem.getDate() + "|" + lastItem.getId();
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
        Expense expense = expenseRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));
        securityUtils.verifyUserAccess(expense.getUser().getId());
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
                .monthName(MonthService.formatMonthDisplayName(expense.getMonth()))
                .yearMonth(expense.getMonth().getYearNum() != null && expense.getMonth().getMonthNum() != null
                        ? YearMonth.of(expense.getMonth().getYearNum(), expense.getMonth().getMonthNum())
                        : null)
                .eventName(expense.getEvent() != null ? expense.getEvent().getName() : null)
                .categoryName(expense.getCategory() != null ? expense.getCategory().getName() : null)
                .userId(expense.getUser().getId())
                .paymentMode(expense.getPaymentMode() != null ? expense.getPaymentMode() : PaymentMode.BANK)
                .creditCardId(expense.getCreditCard() != null ? expense.getCreditCard().getId() : null)
                .creditCardName(expense.getCreditCard() != null ? expense.getCreditCard().getName() : null)
                .reimbursableAmount(expense.getReimbursableAmount() != null ? expense.getReimbursableAmount() : 0)
                .reimbursed(expense.isReimbursed())
                .reimbursedDate(expense.getReimbursedDate())
                .netAmount(expense.getNetAmount())
                .build();
    }

    public List<ExpenseDto> getTop5ByMonth(Long userId, YearMonth yearMonth){
        securityUtils.verifyUserAccess(userId);
        Optional<Month> monthOpt = monthService.getMonthByUserIdAndYearMonth(userId, yearMonth);
        if (monthOpt.isEmpty()) {
            return Collections.emptyList();
        }

        return expenseRepository.findAllByMonthIdInWithDetails(List.of(monthOpt.get().getId())).stream()
                .sorted(Comparator.comparingInt((Expense e) -> e.getAmount() != null ? e.getAmount() : 0).reversed())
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
         securityUtils.verifyUserAccess(userId);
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
             expenses = expenseRepository.findAllByMonthIdInWithDetails(List.of(monthOpt.get().getId()));
         } else {
             // Get all expenses for user
             expenses = expenseRepository.findByFilters(userId, null, null, null, null, null);
         }

        // Sort by date descending (most recent first) and apply limit
        return expenses.stream()
                .sorted(Comparator.comparing(Expense::getDate).reversed())
                .limit(limit != null && limit > 0 ? limit : 20)
                .map(ExpenseService::mapEntityToDTo)
                .toList();
    }

    public ExpenseFeedResponseDto getExpenseFeedWithCursor(Long userId, YearMonth yearMonth, String cursor,
                                                           Integer limit, String fromDate, String toDate, 
                                                           Long categoryId, Long eventId,
                                                           PaymentMode paymentMode, Long creditCardId) {
        securityUtils.verifyUserAccess(userId);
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

        String[] parsedCursor = parseCursor(cursor);
        String cursorDate = parsedCursor[0];
        Long cursorId = parsedCursor[1] != null ? Long.parseLong(parsedCursor[1]) : null;

        // Fetch expenses with cursor pagination (limit + 1 to detect if there are more items)
        List<Expense> expenses = expenseRepository.findFeedWithCursor(
                userId, monthId, cursorDate, cursorId, fromDate, toDate, categoryId, eventId,
                paymentMode, creditCardId, PageRequest.of(0, limit + 1)
        );

        // Check if there are more items
        boolean hasMore = expenses.size() > limit;
        
        // Convert to DTOs and apply limit
        List<ExpenseFeedDto> feedItems = expenses.stream()
                .limit(limit)
                .map(this::mapEntityToFeedDto)
                .toList();

        // Calculate composite next cursor (date|id) so same-date items are never skipped
        String nextCursor = null;
        if (hasMore && !feedItems.isEmpty()) {
            ExpenseFeedDto lastItem = feedItems.get(feedItems.size() - 1);
            nextCursor = lastItem.getDate() + "|" + lastItem.getId();
        }

        return ExpenseFeedResponseDto.builder()
                .items(feedItems)
                .nextCursor(nextCursor)
                .hasMore(hasMore)
                .build();
    }

    private String[] parseCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return new String[]{null, null};
        }
        int sep = cursor.indexOf('|');
        if (sep > 0) {
            String datePart = cursor.substring(0, sep);
            String idPart = cursor.substring(sep + 1);
            try {
                Long.parseLong(idPart);
                return new String[]{datePart, idPart};
            } catch (NumberFormatException ignored) {
            }
        }
        return new String[]{cursor, null};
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
                .monthName(MonthService.formatMonthDisplayName(expense.getMonth()))
                .categoryName(expense.getCategory() != null ? expense.getCategory().getName() : null)
                .eventName(expense.getEvent() != null ? expense.getEvent().getName() : null)
                .paymentMode(expense.getPaymentMode() != null ? expense.getPaymentMode() : PaymentMode.BANK)
                .creditCardId(expense.getCreditCard() != null ? expense.getCreditCard().getId() : null)
                .creditCardName(expense.getCreditCard() != null ? expense.getCreditCard().getName() : null)
                .reimbursableAmount(expense.getReimbursableAmount() != null ? expense.getReimbursableAmount() : 0)
                .reimbursed(expense.isReimbursed())
                .reimbursedDate(expense.getReimbursedDate())
                .netAmount(expense.getNetAmount())
                .build();
    }
}
