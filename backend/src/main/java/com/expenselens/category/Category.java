package com.expenselens.category;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A spending category. {@code userId == null} means a default category everyone shares. */
@Entity
@Table(name = "categories")
public class Category {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(nullable = false, length = 50)
    private String name;

    @Column(length = 10)
    private String icon;

    protected Category() {
        // JPA needs a no-args constructor to build objects from rows
    }

    /** True if this user may file expenses under this category. */
    public boolean isVisibleTo(long currentUserId) {
        return userId == null || userId == currentUserId;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public String getIcon() {
        return icon;
    }
}
