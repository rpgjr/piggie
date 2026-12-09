package com.rpgjr.piggie.model.dto.category;

import java.math.BigDecimal;

import com.rpgjr.piggie.enums.CategoryGroup;

/** limit is the budgeted amount for an item in a linked Expense tracker. sourceId is the budget item it was copied from. */
public record CategoryResponse(Long id, String name, CategoryGroup group, BigDecimal limit, Long sourceId) {
}
