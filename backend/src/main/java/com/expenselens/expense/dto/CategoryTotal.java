package com.expenselens.expense.dto;

import java.math.BigDecimal;

/** One line of the monthly summary. Built directly by the JPQL query in ExpenseRepository. */
public record CategoryTotal(Long categoryId, String categoryName, BigDecimal total, long count) {
}
