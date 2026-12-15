package com.pos.catalog.service;

import com.pos.catalog.dto.request.CategoryRequest;
import com.pos.catalog.dto.response.CategoryDto;
import com.pos.catalog.entity.Category;
import com.pos.catalog.repository.CategoryRepository;
import com.pos.common.error.ApiException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryRepository repo;

    @Transactional(readOnly = true)
    public List<CategoryDto> list() {
        return repo.findAllByOrderByNameAsc().stream().map(CategoryDto::of).toList();
    }

    @Transactional
    public CategoryDto create(CategoryRequest req) {
        if (repo.findByNameIgnoreCase(req.name().trim()).isPresent()) {
            throw ApiException.conflict("CATEGORY_EXISTS", "This category already exists.");
        }
        Category c = new Category();
        c.setName(req.name().trim());
        return CategoryDto.of(repo.save(c));
    }

    @Transactional
    public CategoryDto update(long id, CategoryRequest req) {
        Category c = repo.findById(id)
                .orElseThrow(() -> ApiException.notFound("CATEGORY_NOT_FOUND", "Category not found."));
        repo.findByNameIgnoreCase(req.name().trim()).filter(o -> !o.getId().equals(id)).ifPresent(o -> {
            throw ApiException.conflict("CATEGORY_EXISTS", "This category already exists.");
        });
        c.setName(req.name().trim());
        if (req.active() != null) {
            c.setActive(req.active());
        }
        return CategoryDto.of(c);
    }

    /** Finds a category by name, creating it when missing (imports). Null/blank name → null. */
    @Transactional
    public Long resolveOrCreate(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String clean = name.trim().length() > 80 ? name.trim().substring(0, 80) : name.trim();
        return repo.findByNameIgnoreCase(clean).map(Category::getId).orElseGet(() -> {
            Category c = new Category();
            c.setName(clean);
            return repo.save(c).getId();
        });
    }
}
