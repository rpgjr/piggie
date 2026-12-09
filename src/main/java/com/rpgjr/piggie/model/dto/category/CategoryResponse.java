package com.rpgjr.piggie.model.dto.category;

import com.rpgjr.piggie.enums.CategoryGroup;

public record CategoryResponse(Long id, String name, CategoryGroup group) {
}
