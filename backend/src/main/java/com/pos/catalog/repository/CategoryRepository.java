package com.pos.catalog.repository;

import com.pos.catalog.entity.Category;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    List<Category> findAllByOrderByNameAsc();

    @Query("select c from Category c where lower(c.name) = lower(:name)")
    Optional<Category> findByNameIgnoreCase(@Param("name") String name);
}
