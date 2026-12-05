package com.aditya.supporthub.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aditya.supporthub.dto.AdminDashboardSummary;
import com.aditya.supporthub.dto.UserResponse;
import com.aditya.supporthub.entity.Role;
import com.aditya.supporthub.entity.TicketPriority;
import com.aditya.supporthub.entity.TicketStatus;
import com.aditya.supporthub.repository.TicketRepository;
import com.aditya.supporthub.repository.UserRepository;

@Service
public class AdminDashboardService {

    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;

    public AdminDashboardService(
            TicketRepository ticketRepository,
            UserRepository userRepository) {

        this.ticketRepository = ticketRepository;
        this.userRepository = userRepository;
    }

    // Ticket counters for the admin dashboard
    @Transactional(readOnly = true)
    public AdminDashboardSummary getSummary() {

        Map<String, Long> byStatus = new LinkedHashMap<>();

        for (TicketStatus status : TicketStatus.values()) {
            byStatus.put(status.name(),
                    ticketRepository.countByStatus(status));
        }

        Map<String, Long> byPriority = new LinkedHashMap<>();

        for (TicketPriority priority : TicketPriority.values()) {
            byPriority.put(priority.name(),
                    ticketRepository.countByPriority(priority));
        }

        return new AdminDashboardSummary(
                ticketRepository.count(),
                ticketRepository.countByAssignedToIsNull(),
                ticketRepository.countByAiEscalatedTrue(),
                byStatus,
                byPriority
        );
    }

    // Agents an admin can assign tickets to
    @Transactional(readOnly = true)
    public List<UserResponse> getAgents() {

        return userRepository.findByRole(Role.AGENT)
                .stream()
                .map(user -> new UserResponse(
                        user.getId(),
                        user.getName(),
                        user.getEmail(),
                        user.getRole()))
                .toList();
    }
}
