package com.aditya.supporthub.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.aditya.supporthub.dto.AiAnalysisResponse;
import com.aditya.supporthub.dto.TicketResponse;
import com.aditya.supporthub.entity.Role;
import com.aditya.supporthub.entity.Ticket;
import com.aditya.supporthub.entity.TicketCategory;
import com.aditya.supporthub.entity.TicketPriority;
import com.aditya.supporthub.entity.TicketStatus;
import com.aditya.supporthub.entity.User;
import com.aditya.supporthub.exception.ConflictException;
import com.aditya.supporthub.exception.ForbiddenException;
import com.aditya.supporthub.exception.ResourceNotFoundException;
import com.aditya.supporthub.repository.TicketCommentRepository;
import com.aditya.supporthub.repository.TicketRepository;
import com.aditya.supporthub.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class TicketServiceTest {

    @Mock private TicketRepository ticketRepository;
    @Mock private UserRepository userRepository;
    @Mock private TicketCommentRepository ticketCommentRepository;
    @Mock private TicketHistoryService ticketHistoryService;
    @Mock private TicketAccessService ticketAccessService;
    @Mock private AiClient aiClient;
    @Mock private TicketAttachmentService ticketAttachmentService;

    private TicketService ticketService;

    private User customer;
    private User agentOne;
    private User agentTwo;
    private User admin;

    @BeforeEach
    void setUp() {
        ticketService = new TicketService(
                ticketRepository,
                userRepository,
                ticketCommentRepository,
                ticketHistoryService,
                ticketAccessService,
                aiClient,
                ticketAttachmentService);

        customer = user(1L, "customer@example.com", Role.CUSTOMER);
        agentOne = user(2L, "agent1@example.com", Role.AGENT);
        agentTwo = user(3L, "agent2@example.com", Role.AGENT);
        admin = user(4L, "admin@example.com", Role.ADMIN);
    }

    // ---------------- helpers ----------------

    private User user(Long id, String email, Role role) {
        User user = new User("Name " + id, email, "HASH", role);
        user.setId(id);
        return user;
    }

    private Ticket ticket(Long id, TicketPriority priority, TicketStatus status,
                          User assignedTo, LocalDateTime createdAt) {
        Ticket ticket = new Ticket();
        ticket.setId(id);
        ticket.setTitle("Ticket " + id);
        ticket.setDescription("Description of ticket " + id);
        ticket.setCategory(TicketCategory.TECHNICAL);
        ticket.setPriority(priority);
        ticket.setStatus(status);
        ticket.setCreatedBy(customer);
        ticket.setAssignedTo(assignedTo);
        ticket.setCreatedAt(createdAt);
        ticket.setUpdatedAt(createdAt);
        return ticket;
    }

    private AiAnalysisResponse analysis(boolean escalate) {
        return new AiAnalysisResponse(
                "ACCOUNT", escalate ? "CRITICAL" : "MEDIUM", "NEGATIVE",
                "We are on it.", escalate, 0.85);
    }

    private void givenUserExists(User user) {
        when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
    }

    private void givenSaveReturnsItsArgument() {
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(call -> call.getArgument(0));
    }

    // ================= createTicket =================

    @Test
    void aCriticalAnalysisRaisesThePriorityAndIsRecordedInTheHistory() {
        givenUserExists(customer);
        givenSaveReturnsItsArgument();
        when(aiClient.analyze("Hacked", "My account was hacked")).thenReturn(Optional.of(analysis(true)));

        TicketResponse response = ticketService.createTicket(
                "Hacked", "My account was hacked",
                TicketCategory.ACCOUNT, TicketPriority.LOW, customer.getEmail());

        ArgumentCaptor<Ticket> saved = ArgumentCaptor.forClass(Ticket.class);
        verify(ticketRepository).save(saved.capture());

        assertThat(saved.getValue().getPriority()).isEqualTo(TicketPriority.CRITICAL);
        assertThat(saved.getValue().getAiEscalated()).isTrue();
        assertThat(saved.getValue().getAiSentiment()).isEqualTo("NEGATIVE");
        assertThat(saved.getValue().getAiConfidence()).isEqualTo(0.85);
        assertThat(saved.getValue().getAiSuggestedResponse()).isEqualTo("We are on it.");
        assertThat(saved.getValue().getStatus()).isEqualTo(TicketStatus.OPEN);
        assertThat(response.priority()).isEqualTo("CRITICAL");

        verify(ticketHistoryService).recordHistory(
                any(Ticket.class), eq(customer), eq("TICKET_CREATED"), isNull(), eq("Ticket created"));
        verify(ticketHistoryService).recordHistory(
                any(Ticket.class), eq(customer), eq("AI_PRIORITY_RAISED"), eq("LOW"), eq("CRITICAL"));
    }

    @Test
    void aNormalAnalysisKeepsTheCustomersPriority() {
        givenUserExists(customer);
        givenSaveReturnsItsArgument();
        when(aiClient.analyze("Slow page", "The page is slow")).thenReturn(Optional.of(analysis(false)));

        ticketService.createTicket(
                "Slow page", "The page is slow",
                TicketCategory.TECHNICAL, TicketPriority.LOW, customer.getEmail());

        ArgumentCaptor<Ticket> saved = ArgumentCaptor.forClass(Ticket.class);
        verify(ticketRepository).save(saved.capture());

        assertThat(saved.getValue().getPriority()).isEqualTo(TicketPriority.LOW);
        assertThat(saved.getValue().getAiEscalated()).isFalse();

        verify(ticketHistoryService, never()).recordHistory(
                any(Ticket.class), any(User.class), eq("AI_PRIORITY_RAISED"), any(), any());
    }

    @Test
    void theTicketIsStillSavedWhenTheAiServiceIsDown() {
        givenUserExists(customer);
        givenSaveReturnsItsArgument();
        when(aiClient.analyze("Slow page", "The page is slow")).thenReturn(Optional.empty());

        TicketResponse response = ticketService.createTicket(
                "Slow page", "The page is slow",
                TicketCategory.TECHNICAL, TicketPriority.HIGH, customer.getEmail());

        ArgumentCaptor<Ticket> saved = ArgumentCaptor.forClass(Ticket.class);
        verify(ticketRepository).save(saved.capture());

        assertThat(saved.getValue().getPriority()).isEqualTo(TicketPriority.HIGH);
        assertThat(saved.getValue().getAiSuggestedResponse()).isNull();
        assertThat(saved.getValue().getAiSentiment()).isNull();
        assertThat(saved.getValue().getAiConfidence()).isNull();
        assertThat(saved.getValue().getAiEscalated()).isNull();
        assertThat(response.title()).isEqualTo("Slow page");

        verify(ticketHistoryService).recordHistory(
                any(Ticket.class), eq(customer), eq("TICKET_CREATED"), isNull(), eq("Ticket created"));
    }

    @Test
    void aCustomerDoesNotSeeTheAiAnalysisOfTheirNewTicket() {
        givenUserExists(customer);
        givenSaveReturnsItsArgument();
        when(aiClient.analyze("Hacked", "My account was hacked")).thenReturn(Optional.of(analysis(true)));

        TicketResponse response = ticketService.createTicket(
                "Hacked", "My account was hacked",
                TicketCategory.ACCOUNT, TicketPriority.LOW, customer.getEmail());

        assertThat(response.aiSuggestedResponse()).isNull();
        assertThat(response.aiSentiment()).isNull();
        assertThat(response.aiConfidence()).isNull();
        assertThat(response.aiEscalated()).isNull();
    }

    @Test
    void anAgentCreatingATicketDoesSeeTheAiAnalysis() {
        givenUserExists(agentOne);
        givenSaveReturnsItsArgument();
        when(aiClient.analyze("Hacked", "My account was hacked")).thenReturn(Optional.of(analysis(true)));

        TicketResponse response = ticketService.createTicket(
                "Hacked", "My account was hacked",
                TicketCategory.ACCOUNT, TicketPriority.LOW, agentOne.getEmail());

        assertThat(response.aiSuggestedResponse()).isEqualTo("We are on it.");
        assertThat(response.aiEscalated()).isTrue();
    }

    // ================= customers never see AI data =================

    @Test
    void myTicketsNeverContainAiData() {
        Ticket withAi = ticket(10L, TicketPriority.HIGH, TicketStatus.OPEN, null, LocalDateTime.now());
        withAi.setAiSuggestedResponse("secret draft");
        withAi.setAiSentiment("NEGATIVE");
        withAi.setAiConfidence(0.9);
        withAi.setAiEscalated(true);

        when(ticketRepository.findByCreatedByEmail(customer.getEmail())).thenReturn(List.of(withAi));

        List<TicketResponse> tickets = ticketService.getMyTickets(customer.getEmail());

        assertThat(tickets).hasSize(1);
        assertThat(tickets.get(0).title()).isEqualTo("Ticket 10");
        assertThat(tickets.get(0).aiSuggestedResponse()).isNull();
        assertThat(tickets.get(0).aiSentiment()).isNull();
        assertThat(tickets.get(0).aiConfidence()).isNull();
        assertThat(tickets.get(0).aiEscalated()).isNull();
    }

    @Test
    void aCustomerOpeningATicketDoesNotSeeAiData() {
        Ticket withAi = ticket(10L, TicketPriority.HIGH, TicketStatus.OPEN, agentOne, LocalDateTime.now());
        withAi.setAiSuggestedResponse("secret draft");

        when(ticketAccessService.validateTicketAccess(10L, customer.getEmail())).thenReturn(withAi);
        givenUserExists(customer);

        TicketResponse response = ticketService.getTicketById(10L, customer.getEmail());

        assertThat(response.aiSuggestedResponse()).isNull();
        assertThat(response.title()).isEqualTo("Ticket 10");
    }

    @Test
    void anAgentOpeningATicketDoesSeeAiData() {
        Ticket withAi = ticket(10L, TicketPriority.HIGH, TicketStatus.OPEN, agentOne, LocalDateTime.now());
        withAi.setAiSuggestedResponse("draft for the agent");

        when(ticketAccessService.validateTicketAccess(10L, agentOne.getEmail())).thenReturn(withAi);
        givenUserExists(agentOne);

        TicketResponse response = ticketService.getTicketById(10L, agentOne.getEmail());

        assertThat(response.aiSuggestedResponse()).isEqualTo("draft for the agent");
    }

    // ================= claimTicket =================

    @Test
    void anAgentCanClaimAnUnassignedTicket() {
        LocalDateTime now = LocalDateTime.now();
        Ticket unassigned = ticket(10L, TicketPriority.HIGH, TicketStatus.OPEN, null, now);
        Ticket claimed = ticket(10L, TicketPriority.HIGH, TicketStatus.OPEN, agentOne, now);

        givenUserExists(agentOne);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(unassigned), Optional.of(claimed));
        when(ticketRepository.claimIfUnassigned(eq(10L), eq(agentOne), any(LocalDateTime.class))).thenReturn(1);

        TicketResponse response = ticketService.claimTicket(10L, agentOne.getEmail());

        assertThat(response.assignedToEmail()).isEqualTo("agent1@example.com");

        verify(ticketHistoryService).recordHistory(
                any(Ticket.class), eq(agentOne), eq("AGENT_ASSIGNED"), eq("Unassigned"), eq("agent1@example.com"));
    }

    @Test
    void aTicketAssignedToAnotherAgentCannotBeClaimed() {
        Ticket taken = ticket(10L, TicketPriority.HIGH, TicketStatus.OPEN, agentTwo, LocalDateTime.now());

        givenUserExists(agentOne);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(taken));

        assertThatThrownBy(() -> ticketService.claimTicket(10L, agentOne.getEmail()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already assigned");

        verify(ticketRepository, never()).claimIfUnassigned(any(), any(), any());
    }

    @Test
    void claimingYourOwnTicketAgainChangesNothing() {
        Ticket mine = ticket(10L, TicketPriority.HIGH, TicketStatus.OPEN, agentOne, LocalDateTime.now());

        givenUserExists(agentOne);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(mine));

        TicketResponse response = ticketService.claimTicket(10L, agentOne.getEmail());

        assertThat(response.assignedToEmail()).isEqualTo("agent1@example.com");
        verify(ticketRepository, never()).claimIfUnassigned(any(), any(), any());
        verify(ticketHistoryService, never()).recordHistory(any(), any(), any(), any(), any());
    }

    @Test
    void theSecondAgentLosesWhenTwoClaimAtTheSameTime() {
        Ticket unassigned = ticket(10L, TicketPriority.HIGH, TicketStatus.OPEN, null, LocalDateTime.now());

        givenUserExists(agentTwo);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(unassigned));
        // the database update matched no row: somebody else claimed it first
        when(ticketRepository.claimIfUnassigned(eq(10L), eq(agentTwo), any(LocalDateTime.class))).thenReturn(0);

        assertThatThrownBy(() -> ticketService.claimTicket(10L, agentTwo.getEmail()))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("just claimed");

        verify(ticketHistoryService, never()).recordHistory(any(), any(), any(), any(), any());
    }

    @Test
    void onlyAgentsCanClaim() {
        givenUserExists(customer);
        assertThatThrownBy(() -> ticketService.claimTicket(10L, customer.getEmail()))
                .isInstanceOf(ForbiddenException.class);

        givenUserExists(admin);
        assertThatThrownBy(() -> ticketService.claimTicket(10L, admin.getEmail()))
                .isInstanceOf(ForbiddenException.class);

        verify(ticketRepository, never()).claimIfUnassigned(any(), any(), any());
    }

    @Test
    void claimingAMissingTicketIsNotFound() {
        givenUserExists(agentOne);
        when(ticketRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ticketService.claimTicket(99L, agentOne.getEmail()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ================= getAgentQueue =================

    @Test
    void theQueueShowsUnassignedAndOwnActiveTicketsMostUrgentFirst() {
        LocalDateTime base = LocalDateTime.of(2026, 12, 1, 9, 0);

        Ticket lowOld = ticket(1L, TicketPriority.LOW, TicketStatus.OPEN, null, base);
        Ticket critical = ticket(2L, TicketPriority.CRITICAL, TicketStatus.OPEN, null, base.plusMinutes(30));
        Ticket resolvedUnassigned = ticket(3L, TicketPriority.HIGH, TicketStatus.RESOLVED, null, base);
        Ticket mineMedium = ticket(4L, TicketPriority.MEDIUM, TicketStatus.IN_PROGRESS, agentOne, base.plusMinutes(10));
        Ticket mineClosed = ticket(5L, TicketPriority.HIGH, TicketStatus.CLOSED, agentOne, base);
        Ticket highNew = ticket(6L, TicketPriority.HIGH, TicketStatus.OPEN, null, base.plusMinutes(50));
        Ticket highOld = ticket(7L, TicketPriority.HIGH, TicketStatus.OPEN, null, base.plusMinutes(5));

        givenUserExists(agentOne);
        when(ticketRepository.findByAssignedToIsNull())
                .thenReturn(List.of(lowOld, critical, resolvedUnassigned, highNew, highOld));
        when(ticketRepository.findByAssignedToEmail(agentOne.getEmail()))
                .thenReturn(List.of(mineMedium, mineClosed));

        List<TicketResponse> queue = ticketService.getAgentQueue(agentOne.getEmail());

        // resolved and closed tickets are hidden; CRITICAL first; same priority: oldest first
        assertThat(queue).extracting(TicketResponse::id)
                .containsExactly(2L, 7L, 6L, 4L, 1L);
    }

    @Test
    void theQueueIsEmptyWhenThereIsNothingToDo() {
        givenUserExists(agentOne);
        when(ticketRepository.findByAssignedToIsNull()).thenReturn(List.of());
        when(ticketRepository.findByAssignedToEmail(agentOne.getEmail())).thenReturn(List.of());

        assertThat(ticketService.getAgentQueue(agentOne.getEmail())).isEmpty();
    }

    @Test
    void onlyAgentsCanViewTheQueue() {
        givenUserExists(customer);

        assertThatThrownBy(() -> ticketService.getAgentQueue(customer.getEmail()))
                .isInstanceOf(ForbiddenException.class);
    }
}
