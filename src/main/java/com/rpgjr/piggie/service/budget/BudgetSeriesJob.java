package com.rpgjr.piggie.service.budget;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/** Every day, makes the current cutoff of each repeating budget, so it is ready on its first day. */
@Component
@RequiredArgsConstructor
public class BudgetSeriesJob {

    private static final Logger log = LoggerFactory.getLogger(BudgetSeriesJob.class);

    private final BudgetService budgetService;

    @Scheduled(cron = "0 5 0 * * *", zone = "${app.timezone}")
    public void settleToday() {
        int made = budgetService.settleToday();
        if (made > 0) {
            log.info("Repeating budgets: made {} cutoff(s) for today", made);
        }
    }
}
