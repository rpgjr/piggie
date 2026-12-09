package com.rpgjr.piggie.model.dto.budget;

import com.rpgjr.piggie.enums.CategoryGroup;

/** A section of the budget. Sections are shared by every cutoff; the items inside them belong to one cutoff each. */
public record SetupSection(Long id, String name, CategoryGroup kind) {
}
