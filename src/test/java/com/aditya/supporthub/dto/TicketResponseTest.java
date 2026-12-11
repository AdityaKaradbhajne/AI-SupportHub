package com.aditya.supporthub.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import com.aditya.supporthub.entity.Role;
import com.aditya.supporthub.entity.Ticket;
import com.aditya.supporthub.entity.TicketCategory;
import com.aditya.supporthub.entity.TicketPriority;
import com.aditya.supporthub.entity.TicketStatus;
import com.aditya.supporthub.entity.User;

class TicketResponseTest {

    private Ticket ticketWithAiData() {
        User customer = new User("Cust One", "cust@example.com", "HASH", Role.CUSTOMER);
        customer.setId(7L);

        User agent = new User("Agent One", "agent@example.com", "HASH", Role.AGENT);
        agent.setId(8L);

        Ticket ticket = new Ticket();
        ticket.setId(42L);
        ticket.setTitle("Payment failed");
        ticket.setDescription("Money was deducted twice");
        ticket.setCategory(TicketCategory.BILLING);
        ticket.setStatus(TicketStatus.IN_PROGRESS);
        ticket.setPriority(TicketPriority.HIGH);
        ticket.setCreatedBy(customer);
        ticket.setAssignedTo(agent);
        ticket.setCreatedAt(LocalDateTime.of(2026, 12, 1, 10, 0));
        ticket.setUpdatedAt(LocalDateTime.of(2026, 12, 1, 11, 0));
        ticket.setAiSuggestedResponse("We are checking your payment.");
        ticket.setAiConfidence(0.8);
        ticket.setAiSentiment("NEGATIVE");
        ticket.setAiEscalated(true);
        return ticket;
    }

    @Test
    void fromEntityKeepsTheAiFields() {
        TicketResponse response = TicketResponse.fromEntity(ticketWithAiData());

        assertThat(response.aiSuggestedResponse()).isEqualTo("We are checking your payment.");
        assertThat(response.aiConfidence()).isEqualTo(0.8);
        assertThat(response.aiSentiment()).isEqualTo("NEGATIVE");
        assertThat(response.aiEscalated()).isTrue();
    }

    @Test
    void withoutAiDetailsRemovesOnlyTheAiFields() {
        TicketResponse full = TicketResponse.fromEntity(ticketWithAiData());

        TicketResponse customerView = full.withoutAiDetails();

        // AI data is hidden from customers...
        assertThat(customerView.aiSuggestedResponse()).isNull();
        assertThat(customerView.aiConfidence()).isNull();
        assertThat(customerView.aiSentiment()).isNull();
        assertThat(customerView.aiEscalated()).isNull();

        // ...and everything else is unchanged
        assertThat(customerView.id()).isEqualTo(42L);
        assertThat(customerView.title()).isEqualTo("Payment failed");
        assertThat(customerView.description()).isEqualTo("Money was deducted twice");
        assertThat(customerView.category()).isEqualTo("BILLING");
        assertThat(customerView.status()).isEqualTo("IN_PROGRESS");
        assertThat(customerView.priority()).isEqualTo("HIGH");
        assertThat(customerView.createdByEmail()).isEqualTo("cust@example.com");
        assertThat(customerView.assignedToEmail()).isEqualTo("agent@example.com");
        assertThat(customerView.createdAt()).isEqualTo(full.createdAt());
        assertThat(customerView.updatedAt()).isEqualTo(full.updatedAt());
    }

    @Test
    void withoutAiDetailsDoesNotChangeTheOriginal() {
        TicketResponse full = TicketResponse.fromEntity(ticketWithAiData());

        full.withoutAiDetails();

        assertThat(full.aiSuggestedResponse()).isNotNull();
    }
}
