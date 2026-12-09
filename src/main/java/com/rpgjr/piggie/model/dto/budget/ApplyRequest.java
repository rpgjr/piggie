package com.rpgjr.piggie.model.dto.budget;

import java.util.List;

import jakarta.validation.constraints.Size;

/**
 * Copy one saved budget to other cutoffs.
 * <ul>
 * <li>repeat false: months (2026-12 style, up to 24) and slots (1, 2; default the source's own cutoff) say exactly where.</li>
 * <li>repeat true: the budget repeats from the source's month on, with no end, until it is stopped. slots say which
 * cutoffs. months is ignored.</li>
 * </ul>
 * A cutoff that already has a budget is left alone unless overwrite is set. publish also creates the Expense trackers.
 * preview changes nothing: skipped lists the cutoffs that already have a budget, applied the ones that do not (for chosen months).
 */
public record ApplyRequest(@Size(max = 24) List<String> months, @Size(max = 2) List<Integer> slots, boolean repeat, boolean overwrite,
        boolean publish, boolean preview) {
}
