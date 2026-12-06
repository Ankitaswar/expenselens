package com.expenselens.expense;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.expenselens.category.Category;
import com.expenselens.category.CategoryRepository;
import com.expenselens.common.CurrentUser;
import com.expenselens.common.NotFoundException;
import com.expenselens.common.PageResponse;
import com.expenselens.expense.dto.CategoryTotal;
import com.expenselens.expense.dto.ExpenseRequest;
import com.expenselens.expense.dto.ExpenseResponse;
import com.expenselens.expense.dto.MonthlySummary;

/**
 * Business rules for expenses. Controllers handle HTTP; this class decides what is allowed.
 *
 * <p>{@code @Transactional}: each public method runs in one database transaction. If it throws,
 * every change it made is rolled back.
 */
@Service
@Transactional
public class ExpenseService {

    private final ExpenseRepository expenses;
    private final CategoryRepository categories;
    private final CurrentUser currentUser;

    // Constructor injection: Spring passes the beans in; fields can be final and tests can pass mocks.
    public ExpenseService(ExpenseRepository expenses, CategoryRepository categories, CurrentUser currentUser) {
        this.expenses = expenses;
        this.categories = categories;
        this.currentUser = currentUser;
    }

    public ExpenseResponse create(ExpenseRequest req) {
        long userId = currentUser.id();
        Expense expense = new Expense(userId, req.amount(), req.currencyOrDefault(), req.merchant().trim(),
                usableCategory(req.categoryId(), userId), req.spentOn(), ExpenseSource.MANUAL);
        return ExpenseResponse.from(expenses.save(expense));
    }

    @Transactional(readOnly = true)
    public ExpenseResponse get(long id) {
        return ExpenseResponse.from(owned(id));
    }

    /** Lists the user's expenses, newest first; {@code month} is optional. */
    @Transactional(readOnly = true)
    public PageResponse<ExpenseResponse> list(YearMonth month, Pageable pageable) {
        long userId = currentUser.id();
        Page<Expense> page = (month == null)
                ? expenses.findByUserId(userId, pageable)
                : expenses.findByUserIdAndSpentOnBetween(userId, month.atDay(1), month.atEndOfMonth(), pageable);
        return PageResponse.of(page, ExpenseResponse::from);
    }

    public ExpenseResponse update(long id, ExpenseRequest req) {
        Expense expense = owned(id);
        expense.update(req.amount(), req.currencyOrDefault(), req.merchant().trim(),
                usableCategory(req.categoryId(), currentUser.id()), req.spentOn());
        // No save() call needed: the entity is "managed", so JPA writes the change at commit.
        return ExpenseResponse.from(expense);
    }

    public void delete(long id) {
        expenses.delete(owned(id));
    }

    @Transactional(readOnly = true)
    public MonthlySummary summary(YearMonth month) {
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        List<CategoryTotal> byCategory = expenses.totalsByCategory(currentUser.id(), from, to);

        BigDecimal total = byCategory.stream().map(CategoryTotal::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        long count = byCategory.stream().mapToLong(CategoryTotal::count).sum();
        return new MonthlySummary(month, total, count, byCategory);
    }

    /** The expense, if it exists AND belongs to the current user. Otherwise 404, never 403. */
    private Expense owned(long id) {
        return expenses.findByIdAndUserId(id, currentUser.id())
                .orElseThrow(() -> new NotFoundException("Expense", id));
    }

    private Category usableCategory(long categoryId, long userId) {
        return categories.findById(categoryId)
                .filter(c -> c.isVisibleTo(userId))
                .orElseThrow(() -> new IllegalArgumentException("Unknown categoryId " + categoryId));
    }
}
