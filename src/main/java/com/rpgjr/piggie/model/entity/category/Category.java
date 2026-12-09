package com.rpgjr.piggie.model.entity.category;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.rpgjr.piggie.enums.CategoryGroup;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "categories")
@Getter
@Setter
@NoArgsConstructor
public class Category {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tracker_id", nullable = false, updatable = false)
    private Long trackerId;

    @Column(nullable = false, length = 80)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "group_type", nullable = false)
    private CategoryGroup groupType;

    /** In a Budget tracker: the section this item sits in. */
    @Column(name = "section_id")
    private Long sectionId;

    /** In a linked Expense tracker: the budget item this category was made from. */
    @Column(name = "source_category_id")
    private Long sourceCategoryId;

    /** In a Budget tracker the default amount for new cutoffs. In an Expense tracker the limit for this cutoff. */
    @Column(name = "limit_amount", precision = 14, scale = 2)
    private BigDecimal limitAmount;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "archived_at")
    private LocalDateTime archivedAt;
}
