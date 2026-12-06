package com.expenselens.expense.dto;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/** GET /api/v1/expenses/summary?month=2026-11 */
public record MonthlySummary(YearMonth month, BigDecimal total, long count, List<CategoryTotal> byCategory) {
}
