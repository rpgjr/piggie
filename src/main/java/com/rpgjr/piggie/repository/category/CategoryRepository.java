package com.rpgjr.piggie.repository.category;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.model.entity.category.Category;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    List<Category> findAllByTrackerIdAndArchivedAtIsNullOrderByGroupTypeAscSortOrderAscNameAsc(Long trackerId);

    Optional<Category> findByIdAndTrackerIdAndArchivedAtIsNull(Long id, Long trackerId);

    List<Category> findAllBySectionIdAndArchivedAtIsNull(Long sectionId);

    Optional<Category> findByTrackerIdAndSourceCategoryId(Long trackerId, Long sourceCategoryId);

    long countByTrackerId(Long trackerId);

    /** Gives the entries on a category that carry its old name as their label the new name. */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update Transaction t set t.description = :name where t.categoryId = :categoryId and t.description = :oldName and t.deletedAt is null")
    void renameEntries(@org.springframework.data.repository.query.Param("categoryId") Long categoryId, @org.springframework.data.repository.query.Param("oldName") String oldName, @org.springframework.data.repository.query.Param("name") String name);

    /** Deletes (softly) every entry logged against a category. */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update Transaction t set t.deletedAt = :now, t.updatedAt = :now where t.categoryId = :categoryId and t.deletedAt is null")
    void deleteEntries(@org.springframework.data.repository.query.Param("categoryId") Long categoryId, @org.springframework.data.repository.query.Param("now") java.time.LocalDateTime now);

    /** Entries logged against a category. A category with entries is never dropped. */
    @org.springframework.data.jpa.repository.Query("select count(t) from Transaction t where t.categoryId = :categoryId and t.deletedAt is null")
    long countEntries(@org.springframework.data.repository.query.Param("categoryId") Long categoryId);

    List<Category> findAllByTrackerIdAndSourceCategoryIdIsNotNullAndArchivedAtIsNull(Long trackerId);
}
