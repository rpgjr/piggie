package com.rpgjr.piggie.service.category;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rpgjr.piggie.enums.CategoryGroup;
import com.rpgjr.piggie.exception.ApiException;
import com.rpgjr.piggie.model.dto.auth.AuthUser;
import com.rpgjr.piggie.model.dto.category.CategoryRequest;
import com.rpgjr.piggie.model.dto.category.CategoryResponse;
import com.rpgjr.piggie.model.entity.category.Category;
import com.rpgjr.piggie.repository.category.CategoryRepository;
import com.rpgjr.piggie.service.tracker.TrackerMemberService;

import lombok.RequiredArgsConstructor;

/** The labels a tracker sorts its transactions under. A new tracker gets a starter set the first time they are listed. */
@Service
@RequiredArgsConstructor
public class CategoryService {

    private static final List<String> STARTER_EXPENSE = List.of(
            "Food", "Transport", "Bills", "Shopping", "Health", "Entertainment", "Other");
    private static final List<String> STARTER_INCOME = List.of("Salary", "Other income");

    private final CategoryRepository categoryRepository;
    private final TrackerMemberService memberService;

    @Transactional
    public List<CategoryResponse> list(Long trackerId, AuthUser caller) {
        memberService.requireMember(trackerId, caller);
        if (categoryRepository.countByTrackerId(trackerId) == 0) {
            seed(trackerId);
        }
        return categoryRepository.findAllByTrackerIdAndArchivedAtIsNullOrderByGroupTypeAscSortOrderAscNameAsc(trackerId)
                .stream().map(CategoryService::toResponse).toList();
    }

    @Transactional
    public CategoryResponse create(Long trackerId, CategoryRequest request, AuthUser caller) {
        memberService.requireWrite(trackerId, caller);
        String name = request.name().trim();
        if (name.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NAME_REQUIRED", "Enter a category name.");
        }
        if (categoryRepository.existsByTrackerIdAndGroupTypeAndNameIgnoreCase(trackerId, request.group(), name)) {
            throw new ApiException(HttpStatus.CONFLICT, "CATEGORY_EXISTS", "That category already exists.");
        }
        return toResponse(save(trackerId, name, request.group(), 0));
    }

    /** For other services: the category, if it belongs to this tracker. */
    @Transactional(readOnly = true)
    public Category requireInTracker(Long categoryId, Long trackerId) {
        return categoryRepository.findByIdAndTrackerIdAndArchivedAtIsNull(categoryId, trackerId)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "CATEGORY_NOT_FOUND", "That category does not exist."));
    }

    @Transactional(readOnly = true)
    public String nameOf(Long categoryId) {
        return categoryRepository.findById(categoryId).map(Category::getName).orElse(null);
    }

    private void seed(Long trackerId) {
        for (int i = 0; i < STARTER_EXPENSE.size(); i++) {
            save(trackerId, STARTER_EXPENSE.get(i), CategoryGroup.EXPENSE, i);
        }
        for (int i = 0; i < STARTER_INCOME.size(); i++) {
            save(trackerId, STARTER_INCOME.get(i), CategoryGroup.INCOME, i);
        }
    }

    private Category save(Long trackerId, String name, CategoryGroup group, int order) {
        Category category = new Category();
        category.setTrackerId(trackerId);
        category.setName(name);
        category.setGroupType(group);
        category.setSortOrder(order);
        return categoryRepository.save(category);
    }

    private static CategoryResponse toResponse(Category c) {
        return new CategoryResponse(c.getId(), c.getName(), c.getGroupType());
    }
}
