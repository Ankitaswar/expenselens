package com.expenselens.expense.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * Body of POST and PUT /api/v1/expenses. Spring checks these rules before the controller runs
 * (because of {@code @Valid}) and answers 400 with the list of bad fields.
 */
public record ExpenseRequest(
        @NotNull @Positive @Digits(integer = 10, fraction = 2)
        BigDecimal amount,

        @Pattern(regexp = "[A-Z]{3}", message = "must be a 3-letter currency code like INR")
        String currency,                // optional; defaults to INR

        @NotBlank @Size(max = 200)
        String merchant,

        @NotNull
        Long categoryId,

        @NotNull @PastOrPresent
        LocalDate spentOn) {

    public String currencyOrDefault() {
        return currency == null ? "INR" : currency;
    }
}
