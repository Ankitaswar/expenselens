package com.expenselens.expense;

import java.net.URI;
import java.time.YearMonth;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.expenselens.common.PageResponse;
import com.expenselens.expense.dto.ExpenseRequest;
import com.expenselens.expense.dto.ExpenseResponse;
import com.expenselens.expense.dto.MonthlySummary;

import jakarta.validation.Valid;

/** HTTP only: read the request, call the service, choose the status code. No business rules here. */
@RestController
@RequestMapping("/api/v1/expenses")
public class ExpenseController {

    private static final int MAX_PAGE_SIZE = 100;

    private final ExpenseService service;

    public ExpenseController(ExpenseService service) {
        this.service = service;
    }

    /** POST /api/v1/expenses → 201 Created + Location header pointing at the new expense. */
    @PostMapping
    public ResponseEntity<ExpenseResponse> create(@Valid @RequestBody ExpenseRequest request) {
        ExpenseResponse created = service.create(request);
        return ResponseEntity.created(URI.create("/api/v1/expenses/" + created.id())).body(created);
    }

    /** GET /api/v1/expenses?month=2026-11&page=0&size=20 → newest first. */
    @GetMapping
    public PageResponse<ExpenseResponse> list(
            @RequestParam(required = false) YearMonth month,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE),
                Sort.by(Sort.Order.desc("spentOn"), Sort.Order.desc("id")));
        return service.list(month, pageable);
    }

    /** GET /api/v1/expenses/summary?month=2026-11 → totals by category. */
    @GetMapping("/summary")
    public MonthlySummary summary(@RequestParam YearMonth month) {
        return service.summary(month);
    }

    @GetMapping("/{id}")
    public ExpenseResponse get(@PathVariable long id) {
        return service.get(id);
    }

    /** PUT replaces the whole expense, so the body has every field, like POST. */
    @PutMapping("/{id}")
    public ExpenseResponse update(@PathVariable long id, @Valid @RequestBody ExpenseRequest request) {
        return service.update(id, request);
    }

    /** DELETE → 204 No Content. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
