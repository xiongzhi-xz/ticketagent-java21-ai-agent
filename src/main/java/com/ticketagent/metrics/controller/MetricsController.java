package com.ticketagent.metrics.controller;

import com.ticketagent.common.R;
import com.ticketagent.metrics.dto.DashboardData;
import com.ticketagent.metrics.dto.FailedQuestion;
import com.ticketagent.metrics.service.DashboardService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 指标看板接口 — 仅 ADMIN 可访问。
 */
@RestController
@RequestMapping("/api/metrics")
public class MetricsController {

    private final DashboardService dashboardService;

    public MetricsController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    /**
     * 获取业务看板聚合数据。
     * GET /api/metrics/dashboard
     */
    @GetMapping("/dashboard")
    @PreAuthorize("hasRole('ADMIN')")
    public R<DashboardData> getDashboard() {
        return R.ok(dashboardService.getDashboard());
    }

    /**
     * 获取失败问题 Top N。
     * GET /api/metrics/failed-questions?limit=10
     */
    @GetMapping("/failed-questions")
    @PreAuthorize("hasRole('ADMIN')")
    public R<List<FailedQuestion>> getFailedQuestions(@RequestParam(defaultValue = "10") int limit) {
        return R.ok(dashboardService.getFailedQuestions(limit));
    }
}
