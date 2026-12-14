package com.project.expenseTracker.repository;

import com.project.expenseTracker.entity.Expense;
import com.project.expenseTracker.enums.PaymentMode;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ExpenseRepository extends JpaRepository<Expense, Long> {

    List<Expense> findByMonthId(Long monthId);
    List<Expense> findByEventId(Long eventId);
    long countByUserId(Long userId);

    List<Expense> findByCategoryId(Long categoryId);

    void deleteByMonthId(Long monthId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Expense e set e.category = null where e.category.id = :categoryId")
    int clearCategoryFromExpenses(Long categoryId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Expense e set e.event = null where e.event.id = :eventId")
    int clearEventFromExpenses(Long eventId);

    @Query("""
    select e from Expense e
    join fetch e.month m
    left join fetch e.category c
    left join fetch e.event ev
    left join fetch e.creditCard cc
    join fetch e.user u
    where (:monthNum is null or m.monthNum=:monthNum)
    and (:yearNum is null or m.yearNum=:yearNum)
    and (:categoryName is null or lower(cast(c.name as string))=lower(cast(:categoryName as string)))
    and (:expenseName is null or e.description=:expenseName)
    and(:eventName is null or ev.name=:eventName)
    and (:userId is null or e.user.id=:userId)
    """)
    List<Expense> findByFilters(Long userId, Integer monthNum,Integer yearNum, String categoryName, String expenseName, String eventName);

    List<Expense> findByMonthName(String monthName);
    // Case-insensitive category name lookup
    List<Expense> findByCategoryNameIgnoreCase(String categoryName);

    @Query("""
    select e from Expense e
    join fetch e.month m
    left join fetch e.category c
    left join fetch e.event ev
    left join fetch e.creditCard cc
    join fetch e.user u
    where e.user.id=:userId
    and (:monthId is null or e.month.id=:monthId)
    and (:cursorDate is null or e.date < :cursorDate or (:cursorId is not null and e.date = :cursorDate and e.id < :cursorId))
    and (:fromDate is null or e.date >= :fromDate)
    and (:toDate is null or e.date <= :toDate)
    and (:categoryId is null or e.category.id=:categoryId)
    and (:eventId is null or e.event.id=:eventId)
    and (:paymentMode is null or e.paymentMode=:paymentMode)
    and (:creditCardId is null or cc.id=:creditCardId)
    order by e.date desc, e.id desc
    """)
    List<Expense> findFeedWithCursor(Long userId, Long monthId, String cursorDate, Long cursorId, String fromDate,
                                     String toDate, Long categoryId, Long eventId, PaymentMode paymentMode,
                                     Long creditCardId, Pageable pageable);

    @Query("""
    select e from Expense e
    join fetch e.month m
    left join fetch e.category c
    left join fetch e.event ev
    left join fetch e.creditCard cc
    join fetch e.user u
    where e.user.id=:userId
    and (:monthId is null or e.month.id=:monthId)
    and (:categoryName is null or lower(cast(c.name as string))=lower(cast(:categoryName as string)))
    and (:expenseName is null or lower(cast(e.description as string)) like lower(concat('%', cast(:expenseName as string), '%')))
    and (:fromDate is null or e.date >= :fromDate)
    and (:toDate is null or e.date <= :toDate)
    order by e.date desc
    """)
    List<Expense> findSearchWithFilters(Long userId, Long monthId, String categoryName, String expenseName, 
                                        String fromDate, String toDate);

    @Query("""
    select count(e) from Expense e
    join Month m on m.id=e.month.id
    left join Category c on c.id=e.category.id
    where e.user.id=:userId
    and (:monthId is null or e.month.id=:monthId)
    and (:categoryName is null or lower(cast(c.name as string))=lower(cast(:categoryName as string)))
    and (:expenseName is null or lower(cast(e.description as string)) like lower(concat('%', cast(:expenseName as string), '%')))
    and (:fromDate is null or e.date >= :fromDate)
    and (:toDate is null or e.date <= :toDate)
    """)
    Long countSearchResults(Long userId, Long monthId, String categoryName, String expenseName, 
                            String fromDate, String toDate);

    @Query("""
    select e from Expense e
    join fetch e.month m
    left join fetch e.category c
    left join fetch e.event ev
    left join fetch e.creditCard cc
    join fetch e.user u
    where m.id in :monthIds
    """)
    List<Expense> findAllByMonthIdInWithDetails(List<Long> monthIds);

    @Query("""
    select e from Expense e
    join fetch e.month m
    join fetch e.category c
    left join fetch e.event ev
    left join fetch e.creditCard cc
    join fetch e.user u
    where c.id in :categoryIds
    """)
    List<Expense> findAllByCategoryIdInWithDetails(List<Long> categoryIds);

    @Query("""
    select e from Expense e
    join fetch e.month m
    left join fetch e.category c
    join fetch e.event ev
    left join fetch e.creditCard cc
    join fetch e.user u
    where ev.id in :eventIds
    """)
    List<Expense> findAllByEventIdInWithDetails(List<Long> eventIds);

    long countByCreditCardId(Long creditCardId);

    @Query("""
    select e from Expense e
    left join fetch e.creditCard cc
    where e.user.id = :userId
    and e.paymentMode = :paymentMode
    """)
    List<Expense> findAllByUserIdAndPaymentMode(Long userId, PaymentMode paymentMode);

    @Query("""
    select e from Expense e
    left join fetch e.creditCard cc
    where e.creditCard.id = :creditCardId
    """)
    List<Expense> findAllByCreditCardId(Long creditCardId);
}
