package com.expenselens.category;

public record CategoryResponse(Long id, String name, String icon, boolean isDefault) {

    public static CategoryResponse from(Category c) {
        return new CategoryResponse(c.getId(), c.getName(), c.getIcon(), c.getUserId() == null);
    }
}
