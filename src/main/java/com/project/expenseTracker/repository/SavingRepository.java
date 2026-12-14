package com.project.expenseTracker.repository;

import com.project.expenseTracker.entity.Saving;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SavingRepository extends JpaRepository<Saving, Long> {

    List<Saving> findByMonthId(Long monthId);
    List<Saving> findByEventId(Long eventId);

    List<Saving> findByCategoryId(Long categoryId);

    void deleteByMonthId(Long monthId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Saving s set s.category = null where s.category.id = :categoryId")
    int clearCategoryFromSavings(Long categoryId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Saving s set s.event = null where s.event.id = :eventId")
    int clearEventFromSavings(Long eventId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Saving s set s.savingGoal = null where s.savingGoal.id = :savingGoalId")
    int clearSavingGoalFromSavings(Long savingGoalId);

    @Query("""
    select s from Saving s
    join fetch s.month m
    left join fetch s.category c
    left join fetch s.event ev
    left join fetch s.savingGoal g
    join fetch s.user u
    where u.id = :userId
    order by s.date desc, s.id desc
    """)
    List<Saving> findAllByUserIdWithGoal(Long userId);

    @Query("""
    select s from Saving s
    join fetch s.month m
    left join fetch s.category c
    left join fetch s.event ev
    left join fetch s.savingGoal g
    join fetch s.user u
    where m.id in :monthIds
    """)
    List<Saving> findAllByMonthIdInWithDetails(List<Long> monthIds);

    @Query("""
    select e from Saving e
    join fetch e.month m
    left join fetch e.category c
    left join fetch e.event ev
    left join fetch e.savingGoal g
    join fetch e.user u
    where (:monthNum is null or m.monthNum=:monthNum)
    and (:yearNum is null or m.yearNum=:yearNum)
    and (:categoryName is null or lower(cast(c.name as string))=lower(cast(:categoryName as string)))
    and (:savingName is null or lower(cast(e.description as string))=lower(cast(:savingName as string)))
    and (:userId is null or e.user.id=:userId)
    """)
    List<Saving> findByFilters(Long userId, Integer monthNum,Integer yearNum, String categoryName, String savingName);

    @Query("""
    select s from Saving s
    join fetch s.month m
    join fetch s.category c
    left join fetch s.event ev
    join fetch s.user u
    where c.id in :categoryIds
    """)
    List<Saving> findAllByCategoryIdInWithDetails(List<Long> categoryIds);

    @Query("""
    select s from Saving s
    join fetch s.month m
    left join fetch s.category c
    join fetch s.event ev
    join fetch s.user u
    where ev.id in :eventIds
    """)
    List<Saving> findAllByEventIdInWithDetails(List<Long> eventIds);

    List<Saving> findByMonthName(String monthName);
    List<Saving> findByCategoryNameIgnoreCase(String categoryName);
}
