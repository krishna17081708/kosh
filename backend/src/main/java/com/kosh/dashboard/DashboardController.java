package com.kosh.dashboard;

import com.kosh.auth.AuthenticatedUser;
import com.kosh.dashboard.DashboardService.DashboardSummary;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DashboardController {

    private final DashboardService dashboard;

    public DashboardController(DashboardService dashboard) {
        this.dashboard = dashboard;
    }

    @GetMapping("/api/dashboard/summary")
    public DashboardSummary summary(@AuthenticationPrincipal AuthenticatedUser user,
                                    @RequestParam(defaultValue = "30") int days) {
        return dashboard.summary(user.id(), days);
    }
}
