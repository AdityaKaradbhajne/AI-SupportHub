package com.aditya.supporthub.dto;

import java.util.Map;

public record AdminDashboardSummary(
        long totalTickets,
        long unassignedTickets,
        long aiEscalatedTickets,
        Map<String, Long> ticketsByStatus,
        Map<String, Long> ticketsByPriority
) {
}
