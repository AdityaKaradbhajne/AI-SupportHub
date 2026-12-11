package com.aditya.supporthub.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.aditya.supporthub.entity.Role;
import com.aditya.supporthub.entity.Ticket;
import com.aditya.supporthub.entity.User;
import com.aditya.supporthub.exception.ForbiddenException;
import com.aditya.supporthub.exception.ResourceNotFoundException;
import com.aditya.supporthub.repository.TicketRepository;
import com.aditya.supporthub.repository.UserRepository;

/**
 * Who may change a ticket's status or priority:
 * an ADMIN, or the AGENT the ticket is assigned to. Nobody else.
 */
@ExtendWith(MockitoExtension.class)
class TicketAccessServiceTest {

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private UserRepository userRepository;

    private TicketAccessService accessService;

    private User admin;
    private User agentOne;
    private User agentTwo;
    private User customer;

    @BeforeEach
    void setUp() {
        accessService = new TicketAccessService(ticketRepository, userRepository);

        admin = user(1L, "admin@example.com", Role.ADMIN);
        agentOne = user(2L, "agent1@example.com", Role.AGENT);
        agentTwo = user(3L, "agent2@example.com", Role.AGENT);
        customer = user(4L, "customer@example.com", Role.CUSTOMER);
    }

    private User user(Long id, String email, Role role) {
        User user = new User("Name " + id, email, "HASH", role);
        user.setId(id);
        return user;
    }

    private Ticket ticketAssignedTo(User agent) {
        Ticket ticket = new Ticket();
        ticket.setId(10L);
        ticket.setCreatedBy(customer);
        ticket.setAssignedTo(agent);
        return ticket;
    }

    private void givenTicket(Ticket ticket) {
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(ticket));
    }

    private void givenUser(User user) {
        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
    }

    @Test
    void adminMayManageAnyTicket() {
        Ticket ticket = ticketAssignedTo(agentOne);
        givenTicket(ticket);
        givenUser(admin);

        assertThat(accessService.validateTicketManageAccess(10L, admin.getEmail()))
                .isSameAs(ticket);
    }

    @Test
    void adminMayManageAnUnassignedTicket() {
        Ticket ticket = ticketAssignedTo(null);
        givenTicket(ticket);
        givenUser(admin);

        assertThat(accessService.validateTicketManageAccess(10L, admin.getEmail()))
                .isSameAs(ticket);
    }

    @Test
    void theAssignedAgentMayManageTheTicket() {
        Ticket ticket = ticketAssignedTo(agentOne);
        givenTicket(ticket);
        givenUser(agentOne);

        assertThat(accessService.validateTicketManageAccess(10L, agentOne.getEmail()))
                .isSameAs(ticket);
    }

    @Test
    void anotherAgentMayNotManageTheTicket() {
        givenTicket(ticketAssignedTo(agentOne));
        givenUser(agentTwo);

        assertThatThrownBy(() ->
                accessService.validateTicketManageAccess(10L, agentTwo.getEmail()))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void anAgentMustClaimAnUnassignedTicketFirst() {
        givenTicket(ticketAssignedTo(null));
        givenUser(agentOne);

        assertThatThrownBy(() ->
                accessService.validateTicketManageAccess(10L, agentOne.getEmail()))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("Claim this ticket");
    }

    @Test
    void aCustomerMayNotManageEvenTheirOwnTicket() {
        givenTicket(ticketAssignedTo(agentOne));
        givenUser(customer);

        assertThatThrownBy(() ->
                accessService.validateTicketManageAccess(10L, customer.getEmail()))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void aMissingTicketIsReportedAsNotFound() {
        when(ticketRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() ->
                accessService.validateTicketManageAccess(99L, admin.getEmail()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void aBlankEmailIsRefused() {
        givenTicket(ticketAssignedTo(agentOne));

        assertThatThrownBy(() -> accessService.validateTicketManageAccess(10L, " "))
                .isInstanceOf(ForbiddenException.class);
    }
}
