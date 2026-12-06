package com.expenselens.expense.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.expenselens.expense.Expense;
import com.expenselens.expense.ExpenseSource;

/** What the API returns for one expense. No userId: the caller already knows who they are. */
public record ExpenseResponse(
        Long id,
        BigDecimal amount,
        String currency,
        String merchant,
        Long categoryId,
        String categoryName,
        LocalDate spentOn,
        ExpenseSource source,
        Instant createdAt) {

    public static ExpenseResponse from(Expense e) {
        return new ExpenseResponse(
                e.getId(), e.getAmount(), e.getCurrency(), e.getMerchant(),
                e.getCategory().getId(), e.getCategory().getName(),
                e.getSpentOn(), e.getSource(), e.getCreatedAt());
    }
}
