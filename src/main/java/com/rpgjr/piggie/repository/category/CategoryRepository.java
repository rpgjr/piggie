package com.rpgjr.piggie.repository.category;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.enums.CategoryGroup;
import com.rpgjr.piggie.model.entity.category.Category;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    List<Category> findAllByTrackerIdAndArchivedAtIsNullOrderByGroupTypeAscSortOrderAscNameAsc(Long trackerId);

    Optional<Category> findByIdAndTrackerIdAndArchivedAtIsNull(Long id, Long trackerId);

    boolean existsByTrackerIdAndGroupTypeAndNameIgnoreCase(Long trackerId, CategoryGroup groupType, String name);

    long countByTrackerId(Long trackerId);
}
