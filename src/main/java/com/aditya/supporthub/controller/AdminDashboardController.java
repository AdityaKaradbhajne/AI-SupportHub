package com.aditya.supporthub.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.aditya.supporthub.dto.AdminDashboardSummary;
import com.aditya.supporthub.dto.UserResponse;
import com.aditya.supporthub.service.AdminDashboardService;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminDashboardController {

    private final AdminDashboardService adminDashboardService;

    public AdminDashboardController(
            AdminDashboardService adminDashboardService) {

        this.adminDashboardService = adminDashboardService;
    }

    // Ticket counters by status and priority
    @GetMapping("/dashboard/summary")
    public ResponseEntity<AdminDashboardSummary> getSummary() {

        return ResponseEntity.ok(adminDashboardService.getSummary());
    }

    // List of agents (used by the assign-ticket dropdown)
    @GetMapping("/agents")
    public ResponseEntity<List<UserResponse>> getAgents() {

        return ResponseEntity.ok(adminDashboardService.getAgents());
    }
}
