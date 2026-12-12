package com.project.expenseTracker.repository;

import com.project.expenseTracker.entity.Event;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EventRepository extends JpaRepository<Event, Long> {
    @Query("""
    select ev from Event ev
    join fetch ev.user u
    where u.id = :userId
    """)
    List<Event> findByUserId(Long userId);

    // Case-insensitive lookup for event names scoped by user
    Optional<Event> findByNameIgnoreCaseAndUserId(String name, Long userId);

    // Case-insensitive lookup for event names
    Optional<Event> findByNameIgnoreCase(String name);
}
