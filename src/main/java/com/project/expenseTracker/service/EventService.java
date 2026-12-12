package com.project.expenseTracker.service;

import com.project.expenseTracker.dto.EventDto;
import com.project.expenseTracker.dto.ExpenseDto;
import com.project.expenseTracker.dto.SavingDto;
import com.project.expenseTracker.entity.Category;
import com.project.expenseTracker.entity.Event;
import com.project.expenseTracker.entity.Expense;
import com.project.expenseTracker.entity.Saving;
import com.project.expenseTracker.entity.User;
import com.project.expenseTracker.exception.DuplicateResourceException;
import com.project.expenseTracker.exception.ResourceNotFoundException;
import com.project.expenseTracker.repository.EventRepository;
import com.project.expenseTracker.repository.ExpenseRepository;
import com.project.expenseTracker.repository.SavingRepository;
import com.project.expenseTracker.repository.UserRepository;
import com.project.expenseTracker.security.SecurityUtils;
import jakarta.transaction.Transactional;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@AllArgsConstructor
public class EventService {

    private final EventRepository EventRepository;
    private final UserRepository userRepository;
    private final ExpenseRepository expenseRepository;
    private final SavingRepository savingRepository;
    private final SecurityUtils securityUtils;

    public long createEvent(EventDto EventDto){
        securityUtils.verifyUserAccess(EventDto.getUserId());
        User user = userRepository.findById(EventDto.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + EventDto.getUserId()));
        String cleanName = EventDto.getName().trim();
        if (EventRepository.findByNameIgnoreCaseAndUserId(cleanName, user.getId()).isPresent()) {
            throw new DuplicateResourceException("Event already exists");
        }
        Event Event = mapDtoToEntity(null, EventDto, user);
        Event.setName(cleanName);
        return EventRepository.save(Event).getId();
    }

    public EventDto updateEvent(EventDto EventDto, Long id){
        Event existingEvent = EventRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + id));
        securityUtils.verifyUserAccess(existingEvent.getUser().getId());

        if (EventDto.getName() != null && !EventDto.getName().isBlank()) {
            String cleanName = EventDto.getName().trim();
            if (!existingEvent.getName().equalsIgnoreCase(cleanName)
                    && EventRepository.findByNameIgnoreCaseAndUserId(cleanName, existingEvent.getUser().getId()).isPresent()) {
                throw new DuplicateResourceException("Event already exists");
            }
            existingEvent.setName(cleanName);
        }
        Event Event = EventRepository.save(existingEvent);
        return mapEntityToDto(Event);
    }

    public EventDto getEventById(Long id){
        Event Event = EventRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + id));
        securityUtils.verifyUserAccess(Event.getUser().getId());
        return mapEntityToDto(Event);
    }

    public List<EventDto> getEventByUserId(Long userId){
        securityUtils.verifyUserAccess(userId);
        List<Event> events = EventRepository.findByUserId(userId);
        if (events.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> eventIds = events.stream().map(Event::getId).toList();
        Map<Long, List<ExpenseDto>> expensesByEventId = expenseRepository.findAllByEventIdInWithDetails(eventIds).stream()
                .collect(Collectors.groupingBy(
                        e -> e.getEvent().getId(),
                        Collectors.mapping(ExpenseService::mapEntityToDTo, Collectors.toList())
                ));
        Map<Long, List<SavingDto>> savingsByEventId = savingRepository.findAllByEventIdInWithDetails(eventIds).stream()
                .collect(Collectors.groupingBy(
                        s -> s.getEvent().getId(),
                        Collectors.mapping(SavingService::mapEntityToDTo, Collectors.toList())
                ));

        return events.stream().map(event -> EventDto.builder()
                .id(event.getId())
                .name(event.getName())
                .userId(event.getUser() != null ? event.getUser().getId() : null)
                .expenses(expensesByEventId.getOrDefault(event.getId(), Collections.emptyList()))
                .savings(savingsByEventId.getOrDefault(event.getId(), Collections.emptyList()))
                .build()).toList();
    }

    public List<EventDto> getEvents(Long userId){
        return getEventByUserId(userId);
    }

    @Transactional
    public long deleteEventById(Long id){
        Event event = EventRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found with id: " + id));
        securityUtils.verifyUserAccess(event.getUser().getId());
        expenseRepository.clearEventFromExpenses(id);
        savingRepository.clearEventFromSavings(id);
        EventRepository.deleteById(id);
        return id;
    }

    private Event mapDtoToEntity(Event existingEvent, EventDto EventDto, User user){
        if(existingEvent != null){
            return existingEvent.toBuilder()
                    .name(EventDto.getName())
                    .build();
        }
        return Event.builder()
                .name(EventDto.getName())
                .user(user)
                .build();
    }

    public static EventDto mapEntityToDto(Event event){
        if (event == null) return null;
        return EventDto.builder()
                .id(event.getId())
                .name(event.getName())
                .userId(event.getUser() != null ? event.getUser().getId() : null)
                .expenses(event.getExpenses() != null
                        ? event.getExpenses().stream().map(ExpenseService::mapEntityToDTo).toList()
                        : Collections.emptyList())
                .savings(event.getSavings() != null
                        ? event.getSavings().stream().map(SavingService::mapEntityToDTo).toList()
                        : Collections.emptyList())
                .build();
    }

}
