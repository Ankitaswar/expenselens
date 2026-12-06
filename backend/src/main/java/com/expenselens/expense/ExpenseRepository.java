package com.expenselens.expense;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.expenselens.expense.dto.CategoryTotal;

/**
 * Spring Data writes the SQL for these methods from their names at startup.
 * Every method takes {@code userId}, so a user can never read another user's expenses.
 */
public interface ExpenseRepository extends JpaRepository<Expense, Long> {

    // @EntityGraph loads the category in the same query: avoids the "N+1 queries" problem.
    @EntityGraph(attributePaths = "category")
    Optional<Expense> findByIdAndUserId(Long id, Long userId);

    @EntityGraph(attributePaths = "category")
    Page<Expense> findByUserId(Long userId, Pageable pageable);

    @EntityGraph(attributePaths = "category")
    Page<Expense> findByUserIdAndSpentOnBetween(Long userId, LocalDate from, LocalDate to, Pageable pageable);

    /** Total and count per category for one user and date range, biggest first. */
    @Query("""
            select new com.expenselens.expense.dto.CategoryTotal(c.id, c.name, sum(e.amount), count(e))
            from Expense e join e.category c
            where e.userId = :userId and e.spentOn between :from and :to
            group by c.id, c.name
            order by sum(e.amount) desc
            """)
    List<CategoryTotal> totalsByCategory(@Param("userId") long userId,
                                         @Param("from") LocalDate from,
                                         @Param("to") LocalDate to);
}
