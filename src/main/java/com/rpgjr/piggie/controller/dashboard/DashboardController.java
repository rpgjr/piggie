package com.rpgjr.piggie.controller.dashboard;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rpgjr.piggie.model.dto.dashboard.DashboardResponse;
import com.rpgjr.piggie.security.CurrentUser;
import com.rpgjr.piggie.service.dashboard.DashboardService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping
    public DashboardResponse dashboard() {
        return dashboardService.build(CurrentUser.get());
    }
}
