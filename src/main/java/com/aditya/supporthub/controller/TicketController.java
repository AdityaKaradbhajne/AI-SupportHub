package com.aditya.supporthub.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import com.aditya.supporthub.dto.CreateTicketRequest;
import com.aditya.supporthub.dto.TicketResponse;
import com.aditya.supporthub.dto.UpdateTicketPriorityRequest;
import com.aditya.supporthub.dto.UpdateTicketStatusRequest;
import com.aditya.supporthub.service.TicketService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/tickets")
public class TicketController {

    private final TicketService ticketService;

    // Constructor Injection
    public TicketController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    // =====================================================
    // 1. CREATE TICKET - AUTHENTICATED USER
    // =====================================================

    @PostMapping
    public ResponseEntity<TicketResponse> createTicket(
            @Valid @RequestBody CreateTicketRequest request,
            Authentication authentication) {

        String userEmail = authentication.getName();

        TicketResponse ticket = ticketService.createTicket(
                request.getTitle(),
                request.getDescription(),
                request.getCategory(),
                request.getPriority(),
                userEmail
        );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ticket);
    }

    // =====================================================
    // 2. GET MY TICKETS
    // =====================================================

    @GetMapping("/my")
    public ResponseEntity<List<TicketResponse>> getMyTickets(
            Authentication authentication) {

        String userEmail = authentication.getName();

        List<TicketResponse> tickets =
                ticketService.getMyTickets(userEmail);

        return ResponseEntity.ok(tickets);
    }

    // =====================================================
    // 3. GET ALL TICKETS - ADMIN ONLY
    // =====================================================

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    public ResponseEntity<List<TicketResponse>> getAllTickets() {

        List<TicketResponse> tickets =
                ticketService.getAllTickets();

        return ResponseEntity.ok(tickets);
    }

    // =====================================================
    // 4. GET ASSIGNED TICKETS - AGENT ONLY
    // =====================================================

    @PreAuthorize("hasRole('AGENT')")
    @GetMapping("/assigned")
    public ResponseEntity<List<TicketResponse>> getAssignedTickets(
            Authentication authentication) {

        String agentEmail = authentication.getName();

        List<TicketResponse> tickets =
                ticketService.getAssignedTickets(agentEmail);

        return ResponseEntity.ok(tickets);
    }

    // =====================================================
    // 5. GET UNASSIGNED TICKETS - ADMIN ONLY
    // =====================================================

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/unassigned")
    public ResponseEntity<List<TicketResponse>> getUnassignedTickets() {

        List<TicketResponse> tickets =
                ticketService.getUnassignedTickets();

        return ResponseEntity.ok(tickets);
    }

    // =====================================================
    // 6. ASSIGN TICKET TO AGENT - ADMIN ONLY
    // =====================================================

    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/{id}/assign/{agentId}")
    public ResponseEntity<TicketResponse> assignTicketToAgent(
            @PathVariable Long id,
            @PathVariable Long agentId,
            Authentication authentication) {

        String adminEmail = authentication.getName();

        TicketResponse assignedTicket =
                ticketService.assignTicketToAgent(
                        id,
                        agentId,
                        adminEmail
                );

        return ResponseEntity.ok(assignedTicket);
    }

    // =====================================================
    // 6A. AGENT QUEUE - AGENT ONLY
    // Unassigned tickets plus the agent's own active tickets
    // =====================================================

    @PreAuthorize("hasRole('AGENT')")
    @GetMapping("/queue")
    public ResponseEntity<List<TicketResponse>> getAgentQueue(
            Authentication authentication) {

        String agentEmail = authentication.getName();

        List<TicketResponse> tickets =
                ticketService.getAgentQueue(agentEmail);

        return ResponseEntity.ok(tickets);
    }

    // =====================================================
    // 6B. CLAIM TICKET - AGENT ONLY
    // =====================================================

    @PreAuthorize("hasRole('AGENT')")
    @PatchMapping("/{id}/claim")
    public ResponseEntity<TicketResponse> claimTicket(
            @PathVariable Long id,
            Authentication authentication) {

        String agentEmail = authentication.getName();

        TicketResponse claimedTicket =
                ticketService.claimTicket(id, agentEmail);

        return ResponseEntity.ok(claimedTicket);
    }

    // =====================================================
    // 7. GET TICKET BY ID
    // =====================================================

    @GetMapping("/{id}")
    public ResponseEntity<TicketResponse> getTicketById(
            @PathVariable Long id,
            Authentication authentication) {

        String userEmail = authentication.getName();

        TicketResponse ticket =
                ticketService.getTicketById(id, userEmail);

        return ResponseEntity.ok(ticket);
    }

    // =====================================================
    // 8. UPDATE TICKET STATUS - AGENT AND ADMIN
    // =====================================================

    @PreAuthorize("hasAnyRole('AGENT', 'ADMIN')")
    @PatchMapping("/{id}/status")
    public ResponseEntity<TicketResponse> updateTicketStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateTicketStatusRequest request,
            Authentication authentication) {

        String userEmail = authentication.getName();

        TicketResponse updatedTicket =
                ticketService.updateTicketStatus(
                        id,
                        request.getStatus(),
                        userEmail
                );

        return ResponseEntity.ok(updatedTicket);
    }

    // =====================================================
    // 9. UPDATE TICKET PRIORITY - AGENT AND ADMIN
    // =====================================================

    @PreAuthorize("hasAnyRole('AGENT', 'ADMIN')")
    @PatchMapping("/{id}/priority")
    public ResponseEntity<TicketResponse> updateTicketPriority(
            @PathVariable Long id,
            @Valid @RequestBody UpdateTicketPriorityRequest request,
            Authentication authentication) {

        String userEmail = authentication.getName();

        TicketResponse updatedTicket =
                ticketService.updateTicketPriority(
                        id,
                        request.getPriority(),
                        userEmail
                );

        return ResponseEntity.ok(updatedTicket);
    }

    // =====================================================
    // 10. DELETE TICKET - ADMIN ONLY
    // =====================================================

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteTicket(
            @PathVariable Long id) {

        ticketService.deleteTicket(id);

        return ResponseEntity.noContent().build();
    }
}