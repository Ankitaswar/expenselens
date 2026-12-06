package com.expenselens.category;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    /** Default categories plus the user's own, sorted by name. */
    @Query("select c from Category c where c.userId is null or c.userId = :userId order by c.name")
    List<Category> findVisibleTo(@Param("userId") long userId);
}
