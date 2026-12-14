package com.project.expenseTracker.service;

import com.project.expenseTracker.dto.CategoryDto;
import com.project.expenseTracker.dto.SavingDto;
import com.project.expenseTracker.dto.MonthDto;
import com.project.expenseTracker.entity.*;
import com.project.expenseTracker.exception.InvalidRequestException;
import com.project.expenseTracker.exception.ResourceNotFoundException;
import com.project.expenseTracker.repository.*;
import com.project.expenseTracker.security.SecurityUtils;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Service
@AllArgsConstructor
public class SavingService {

    private final SavingRepository savingRepository;
    private final MonthRepository monthRepository;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final MonthService monthService;
    private final CategoryService categoryService;
    private final EventRepository eventRepository;
    private final SavingGoalRepository savingGoalRepository;
    private final SecurityUtils securityUtils;

    public long createSaving(SavingDto savingDto) {
        securityUtils.verifyUserAccess(savingDto.getUserId());
        User user = userRepository.findById(savingDto.getUserId()).orElseThrow(
                () -> new ResourceNotFoundException("User not found")
        );

        YearMonth targetYearMonth = savingDto.getYearMonth();
        if (savingDto.getDate() != null && !savingDto.getDate().isBlank()) {
            try {
                targetYearMonth = YearMonth.from(LocalDate.parse(savingDto.getDate()));
            } catch (Exception ignored) {
            }
        }

        Optional<Month> monthOptional = monthService.getMonthByUserIdAndYearMonth(user.getId(), targetYearMonth);
        Month month;
        if (monthOptional.isEmpty()) {
            String autoMonthName = savingDto.getMonthName();
            if ((autoMonthName == null || autoMonthName.isBlank()) && targetYearMonth != null) {
                autoMonthName = MonthService.formatMonthTitleCase(targetYearMonth.getMonth()) + "," + targetYearMonth.getYear();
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
            month = monthOptional.get();
        }

        Optional<Category> category = Optional.empty();
        if (savingDto.getCategoryName() != null && !savingDto.getCategoryName().isEmpty()) {
            // Use case-insensitive lookup for category names
            category = categoryRepository.findByNameIgnoreCaseAndMonthIdAndUserId(savingDto.getCategoryName(), month.getId(), user.getId());
            if(category.isEmpty()){
                Long categoryId = categoryService.createCategory(CategoryDto.builder()
                        .name(savingDto.getCategoryName())
                        .userId(user.getId())
                        .monthName(MonthService.formatMonthDisplayName(month))
                        .yearMonth(targetYearMonth)
                        .build());
                category = categoryRepository.findById(categoryId);
            }
        }

        // Use case-insensitive lookup for events scoped by user
        Optional<Event> event = Optional.empty();
        if (savingDto.getEventName() != null && !savingDto.getEventName().isBlank()) {
            String cleanEvent = savingDto.getEventName().trim();
            event = eventRepository.findByNameIgnoreCaseAndUserId(cleanEvent, user.getId());
            if (event.isEmpty()) {
                event = Optional.of(eventRepository.save(Event.builder()
                        .name(cleanEvent)
                        .user(user)
                        .build()));
            }
        }

        SavingGoal savingGoal = resolveSavingGoal(user.getId(), savingDto.getSavingGoalId());
        Saving saving = mapDtoToEntity(null, savingDto, month, category.orElse(null), user, event.orElse(null));
        saving.setSavingGoal(savingGoal);
        return savingRepository.save(saving).getId();
    }

    public SavingDto updateSaving(SavingDto savingDto, Long savingId){
        Saving existingSaving = savingRepository.findById(savingId).orElseThrow(
                () -> new ResourceNotFoundException("Saving not found"));
        securityUtils.verifyUserAccess(existingSaving.getUser().getId());

        if (savingDto.getDescription() != null) {
            existingSaving.setDescription(savingDto.getDescription());
        }
        if (savingDto.getAmount() != null) {
            existingSaving.setAmount(savingDto.getAmount());
        }
        if (savingDto.getDate() != null && !savingDto.getDate().isBlank()) {
            existingSaving.setDate(savingDto.getDate());
            try {
                YearMonth newYm = YearMonth.from(LocalDate.parse(savingDto.getDate()));
                Month currentMonth = existingSaving.getMonth();
                if (currentMonth == null || currentMonth.getYearNum() == null || currentMonth.getMonthNum() == null
                        || currentMonth.getYearNum() != newYm.getYear() || currentMonth.getMonthNum() != newYm.getMonthValue()) {
                    Month targetMonth = monthService.getMonthByUserIdAndYearMonth(existingSaving.getUser().getId(), newYm)
                            .orElseGet(() -> {
                                String mName = MonthService.formatMonthTitleCase(newYm.getMonth()) + "," + newYm.getYear();
                                Long mId = monthService.createMonth(MonthDto.builder()
                                        .name(mName)
                                        .userId(existingSaving.getUser().getId())
                                        .yearMonth(newYm)
                                        .earning(0.0)
                                        .copyPreviousCategories(true)
                                        .build());
                                return monthRepository.findById(mId).orElse(currentMonth);
                            });
                    existingSaving.setMonth(targetMonth);
                }
            } catch (Exception ignored) {
            }
        }
        if (savingDto.getCategoryName() != null && !savingDto.getCategoryName().isBlank()) {
            Month month = existingSaving.getMonth();
            Long userId = existingSaving.getUser().getId();
            Optional<Category> category = categoryRepository.findByNameIgnoreCaseAndMonthIdAndUserId(
                    savingDto.getCategoryName(), month.getId(), userId);
            if (category.isEmpty()) {
                Long categoryId = categoryService.createCategory(CategoryDto.builder()
                        .name(savingDto.getCategoryName())
                        .userId(userId)
                        .monthName(MonthService.formatMonthDisplayName(month))
                        .yearMonth(month.getYearNum() != null && month.getMonthNum() != null
                                ? YearMonth.of(month.getYearNum(), month.getMonthNum())
                                : null)
                        .build());
                category = categoryRepository.findById(categoryId);
            }
            existingSaving.setCategory(category.orElse(null));
        }
        if (savingDto.getEventName() != null && !savingDto.getEventName().isBlank()) {
            String cleanEvent = savingDto.getEventName().trim();
            Optional<Event> event = eventRepository.findByNameIgnoreCaseAndUserId(cleanEvent, existingSaving.getUser().getId());
            if (event.isEmpty()) {
                event = Optional.of(eventRepository.save(Event.builder()
                        .name(cleanEvent)
                        .user(existingSaving.getUser())
                        .build()));
            }
            existingSaving.setEvent(event.orElse(null));
        } else if (savingDto.getEventName() != null && savingDto.getEventName().isBlank()) {
            existingSaving.setEvent(null);
        }

        if (savingDto.getSavingGoalId() != null) {
            existingSaving.setSavingGoal(resolveSavingGoal(existingSaving.getUser().getId(), savingDto.getSavingGoalId()));
        } else if (savingDto.getSavingGoalId() == null && existingSaving.getSavingGoal() != null) {
            existingSaving.setSavingGoal(null);
        }

        Saving saving = savingRepository.save(existingSaving);
        return mapEntityToDTo(saving);
    }

    private SavingGoal resolveSavingGoal(Long userId, Long savingGoalId) {
        if (savingGoalId == null) {
            return null;
        }
        SavingGoal goal = savingGoalRepository.findById(savingGoalId)
                .orElseThrow(() -> new ResourceNotFoundException("Savings goal not found"));
        if (!goal.getUser().getId().equals(userId)) {
            throw new InvalidRequestException("Savings goal does not belong to user");
        }
        return goal;
    }

    public SavingDto getSavingById(Long id){
        Saving saving = savingRepository.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Saving not found"));
        securityUtils.verifyUserAccess(saving.getUser().getId());
        return mapEntityToDTo(saving);
    }

    public List<SavingDto> getSavings(Long userId, YearMonth yearMonth, String categoryName, String savingName){
        securityUtils.verifyUserAccess(userId);
        List<Saving> savings = savingRepository.findByFilters(userId, yearMonth == null ? null : yearMonth.getMonthValue(),
                yearMonth == null ? null : yearMonth.getYear(), categoryName, savingName);
        return savings.stream().map(SavingService::mapEntityToDTo).sorted(Comparator.comparing(SavingDto::getDate)).toList();
    }

    public long deleteSavingById(Long id){
        Saving saving = savingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Saving not found"));
        securityUtils.verifyUserAccess(saving.getUser().getId());
        savingRepository.deleteById(id);
        return id;
    }

    private Saving mapDtoToEntity(Saving existingSaving, SavingDto savingDto, Month month, Category category, User user, Event event) {
        if(existingSaving != null){
            existingSaving.setDescription(savingDto.getDescription());
            existingSaving.setAmount(savingDto.getAmount());
            existingSaving.setDate(savingDto.getDate());
            return existingSaving;
        }
        return Saving.builder()
                .amount(savingDto.getAmount())
                .description(savingDto.getDescription())
                .date(savingDto.getDate())
                .month(month)
                .category(category)
                .event(event)
                .user(user)
                .build();
    }

    public static SavingDto mapEntityToDTo(Saving saving){
        return SavingDto.builder()
                .id(saving.getId())
                .amount(saving.getAmount())
                .description(saving.getDescription())
                .date(saving.getDate())
                .monthName(MonthService.formatMonthDisplayName(saving.getMonth()))
                .yearMonth(saving.getMonth().getYearNum() != null && saving.getMonth().getMonthNum() != null
                        ? YearMonth.of(saving.getMonth().getYearNum(), saving.getMonth().getMonthNum())
                        : null)
                .eventName(saving.getEvent() != null ? saving.getEvent().getName() : null)
                .categoryName(saving.getCategory() != null ? saving.getCategory().getName() : null)
                .userId(saving.getUser().getId())
                .savingGoalId(saving.getSavingGoal() != null ? saving.getSavingGoal().getId() : null)
                .savingGoalName(saving.getSavingGoal() != null ? saving.getSavingGoal().getName() : null)
                .build();
    }

    public List<SavingDto> getTop5ByMonth(Long userId, YearMonth yearMonth){
        securityUtils.verifyUserAccess(userId);
        if (yearMonth == null) {
            return Collections.emptyList();
        }
        return savingRepository.findByFilters(userId, yearMonth.getMonthValue(), yearMonth.getYear(), null, null).stream()
                .sorted(Comparator.comparingInt((Saving s) -> s.getAmount() != null ? s.getAmount() : 0).reversed())
                .limit(5)
                .map(SavingService::mapEntityToDTo)
                .toList();
    }
}
