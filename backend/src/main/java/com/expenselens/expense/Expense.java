package com.expenselens.expense;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.expenselens.category.Category;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/**
 * One row of the {@code expenses} table.
 *
 * <p>Entities stay inside the service layer. The API sends and receives records
 * ({@code ExpenseRequest}, {@code ExpenseResponse}), so the table and the JSON can change separately.
 */
@Entity
@Table(name = "expenses")
public class Expense {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)   // Postgres generates the id
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;                             // never double for money

    @JdbcTypeCode(SqlTypes.CHAR)                           // column is CHAR(3), not VARCHAR
    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, length = 200)
    private String merchant;

    // Many expenses point to one category. LAZY: load the category only when it is used.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id")
    private Category category;

    @Column(name = "spent_on", nullable = false)
    private LocalDate spentOn;

    @Enumerated(EnumType.STRING)                           // store 'MANUAL', not 0
    @Column(nullable = false, length = 10)
    private ExpenseSource source;

    @Column(name = "raw_text")
    private String rawText;

    @Column(name = "ai_confidence")
    private Double aiConfidence;

    @Column(name = "user_corrected", nullable = false)
    private boolean userCorrected;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Expense() {
        // for JPA
    }

    public Expense(long userId, BigDecimal amount, String currency, String merchant,
                   Category category, LocalDate spentOn, ExpenseSource source) {
        this.userId = userId;
        this.source = source;
        update(amount, currency, merchant, category, spentOn);
    }

    /** Replaces the editable fields. Used by create and by PUT. */
    public void update(BigDecimal amount, String currency, String merchant, Category category, LocalDate spentOn) {
        this.amount = amount.setScale(2, RoundingMode.HALF_UP);   // always 2 decimals, like NUMERIC(12,2)
        this.currency = currency;
        this.merchant = merchant;
        this.category = category;
        this.spentOn = spentOn;
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public String getMerchant() {
        return merchant;
    }

    public Category getCategory() {
        return category;
    }

    public LocalDate getSpentOn() {
        return spentOn;
    }

    public ExpenseSource getSource() {
        return source;
    }

    public String getRawText() {
        return rawText;
    }

    public Double getAiConfidence() {
        return aiConfidence;
    }

    public boolean isUserCorrected() {
        return userCorrected;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
