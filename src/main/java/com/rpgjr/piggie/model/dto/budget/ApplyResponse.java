package com.rpgjr.piggie.model.dto.budget;

import java.util.List;

/** Each entry is a month and cutoff, like 2027-01/1. repeating is true when the budget now repeats with no end. */
public record ApplyResponse(List<String> applied, List<String> skipped, boolean repeating) {
}
