package com.expenselens.category;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.expenselens.common.CurrentUser;

@RestController
@RequestMapping("/api/v1/categories")
public class CategoryController {

    private final CategoryRepository categories;
    private final CurrentUser currentUser;

    public CategoryController(CategoryRepository categories, CurrentUser currentUser) {
        this.categories = categories;
        this.currentUser = currentUser;
    }

    /** GET /api/v1/categories: the list the "Add expense" form shows in its dropdown. */
    @GetMapping
    public List<CategoryResponse> list() {
        return categories.findVisibleTo(currentUser.id()).stream().map(CategoryResponse::from).toList();
    }
}
