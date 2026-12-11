package com.eventpro.controller;

import com.eventpro.dto.response.dashboards.AdminOverviewResponse;
import com.eventpro.service.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiPaths.ADMIN)
@RequiredArgsConstructor
public class AdminController {
    private final DashboardService service;

    @GetMapping("/dashboard")
    public AdminOverviewResponse overview() {
        DashboardService.AdminOverview overview = this.service.adminOverview();
        return AdminOverviewResponse.builder()
                .users(overview.users())
                .events(overview.events())
                .publishedEvents(overview.publishedEvents())
                .reservations(overview.reservations())
                .confirmedReservations(overview.confirmedReservations())
                .ticketsIssued(overview.ticketsIssued())
                .build();
    }
}
