package com.rpgjr.piggie.service.category;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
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

/**
 * The labels money is sorted under. In a Budget tracker they are the budget items, each tied to one cutoff by a budget line. Names do not have to be unique. In a linked Expense tracker
 * they are copies of those items, each carrying the limit for that cutoff.
 */
@Service
@RequiredArgsConstructor
public class CategoryService {

    /** One item to copy into an Expense tracker. */
    public record ItemSpec(Long sourceId, String name, CategoryGroup group, BigDecimal limit) {
    }

    private final CategoryRepository categoryRepository;
    private final TrackerMemberService memberService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<CategoryResponse> list(Long trackerId, AuthUser caller) {
        memberService.requireMember(trackerId, caller);
        return activeOf(trackerId).stream().map(CategoryService::toResponse).toList();
    }

    /** A person adds a category of their own while logging an entry. */
    @Transactional
    public CategoryResponse create(Long trackerId, CategoryRequest request, AuthUser caller) {
        memberService.requireWrite(trackerId, caller);
        return toResponse(createItem(trackerId, null, request.name(), request.group(), null));
    }

    // ---- for other services; the caller has already checked access ----

    @Transactional(readOnly = true)
    public List<Category> activeOf(Long trackerId) {
        return categoryRepository.findAllByTrackerIdAndArchivedAtIsNullOrderByGroupTypeAscSortOrderAscNameAsc(trackerId);
    }

    @Transactional
    public Category createItem(Long trackerId, Long sectionId, String rawName, CategoryGroup group, BigDecimal limit) {
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NAME_REQUIRED", "Enter a name.");
        }
        Category category = new Category();
        category.setTrackerId(trackerId);
        category.setSectionId(sectionId);
        category.setName(name);
        category.setGroupType(group);
        category.setLimitAmount(limit);
        category.setSortOrder((int) categoryRepository.countByTrackerId(trackerId));
        return categoryRepository.save(category);
    }

    /** The Expense tracker's copy of a budget item. */
    @Transactional(readOnly = true)
    public Long linkedIdOf(Long expenseTrackerId, Long sourceId) {
        return categoryRepository.findByTrackerIdAndSourceCategoryId(expenseTrackerId, sourceId).map(Category::getId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CATEGORY_NOT_FOUND", "That category does not exist."));
    }

    /** Entries logged against a category. */
    @Transactional(readOnly = true)
    public long entryCount(Long categoryId) {
        return categoryRepository.countEntries(categoryId);
    }

    /** The given categories that are still active. */
    @Transactional(readOnly = true)
    public List<Category> byIds(java.util.Collection<Long> ids) {
        return ids.isEmpty() ? List.of() : categoryRepository.findAllById(ids).stream().filter(c -> c.getArchivedAt() == null).toList();
    }

    @Transactional
    public void rename(Long trackerId, Long itemId, String rawName) {
        Category category = requireInTracker(itemId, trackerId);
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NAME_REQUIRED", "Enter a name.");
        }
        if (!name.equals(category.getName())) {
            category.setName(name);
            categoryRepository.save(category);
        }
    }

    @Transactional
    public void archive(Long trackerId, Long itemId) {
        // Removing a section archives its items but leaves their budget lines, so a later save can ask again. Already gone is fine.
        Category category = categoryRepository.findByIdAndTrackerIdAndArchivedAtIsNull(itemId, trackerId).orElse(null);
        if (category == null) {
            return;
        }
        category.setArchivedAt(LocalDateTime.now(clock));
        categoryRepository.save(category);
    }

    @Transactional
    public void archiveSection(Long sectionId) {
        for (Category c : categoryRepository.findAllBySectionIdAndArchivedAtIsNull(sectionId)) {
            c.setArchivedAt(LocalDateTime.now(clock));
            categoryRepository.save(c);
        }
    }

    /** The category, if it belongs to this tracker. */
    @Transactional(readOnly = true)
    public Category requireInTracker(Long categoryId, Long trackerId) {
        return categoryRepository.findByIdAndTrackerIdAndArchivedAtIsNull(categoryId, trackerId)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "CATEGORY_NOT_FOUND", "That category does not exist."));
    }

    @Transactional(readOnly = true)
    public String nameOf(Long categoryId) {
        return categoryRepository.findById(categoryId).map(Category::getName).orElse(null);
    }

    /**
     * Brings the Expense tracker's categories up to date with one cutoff of its budget: one per item, with its limit. An
     * item that was already copied keeps its row (and the entries on it) and only gets the new name and limit. Other
     * cutoffs' items are left alone. removedSourceIds are items this cutoff no longer has: an income item goes with its entries,
     * a spending item goes too unless entries were logged on it.
     */
    @Transactional
    public void syncLinked(Long expenseTrackerId, List<ItemSpec> items, java.util.Collection<Long> removedSourceIds) {
        for (ItemSpec item : items) {
            Category existing = categoryRepository.findByTrackerIdAndSourceCategoryId(expenseTrackerId, item.sourceId())
                    .orElse(null);
            if (existing == null) {
                Category copy = createItem(expenseTrackerId, null, item.name(), item.group(), item.limit());
                copy.setSourceCategoryId(item.sourceId());
                categoryRepository.save(copy);
            } else {
                String newName = item.name().trim();
                // Money in is labelled with the name of its income item, so a rename shows on those entries too.
                if (existing.getGroupType() == CategoryGroup.INCOME && !newName.equals(existing.getName())) {
                    categoryRepository.renameEntries(existing.getId(), existing.getName(), newName);
                }
                existing.setName(newName);
                existing.setLimitAmount(item.limit());
                existing.setArchivedAt(null);
                categoryRepository.save(existing);
            }
        }
        // An item the cutoff no longer has leaves the expense tracker too, unless entries were logged on it. Those keep
        // their category, now with no limit.
        for (Long sourceId : removedSourceIds) {
            categoryRepository.findByTrackerIdAndSourceCategoryId(expenseTrackerId, sourceId).ifPresent(c -> {
                if (c.getGroupType() == CategoryGroup.INCOME) {
                    // Money in belongs to its income item. When the budget drops the item, its entries go with it.
                    categoryRepository.deleteEntries(c.getId(), LocalDateTime.now(clock));
                    c.setArchivedAt(LocalDateTime.now(clock));
                } else if (categoryRepository.countEntries(c.getId()) == 0) {
                    c.setArchivedAt(LocalDateTime.now(clock));
                } else {
                    c.setLimitAmount(null);
                }
                categoryRepository.save(c);
            });
        }
    }

    private static CategoryResponse toResponse(Category c) {
        return new CategoryResponse(c.getId(), c.getName(), c.getGroupType(), c.getLimitAmount(), c.getSourceCategoryId());
    }
}
