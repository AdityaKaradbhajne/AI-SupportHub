package com.aditya.supporthub.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.aditya.supporthub.entity.Ticket;
import com.aditya.supporthub.entity.TicketPriority;
import com.aditya.supporthub.entity.TicketStatus;
import com.aditya.supporthub.entity.User;

public interface TicketRepository extends JpaRepository<Ticket, Long> {

    // Find tickets created by a particular user
    List<Ticket> findByCreatedByEmail(String email);

    // Find a ticket by ID and load its creator
    @Override
    @EntityGraph(attributePaths = {"createdBy"})
    Optional<Ticket> findById(Long id);

    // Find tickets assigned to a particular agent
    List<Ticket> findByAssignedToEmail(String email);

    // Find tickets that have not been assigned to an agent
    List<Ticket> findByAssignedToIsNull();

    // Dashboard counters
    long countByStatus(TicketStatus status);

    long countByPriority(TicketPriority priority);

    long countByAssignedToIsNull();

    long countByAiEscalatedTrue();

    // Atomic claim: assigns the ticket only if nobody has claimed it yet.
    // Returns 1 if the claim succeeded and 0 if the ticket was already assigned.
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Ticket t SET t.assignedTo = :agent, t.updatedAt = :now "
            + "WHERE t.id = :id AND t.assignedTo IS NULL")
    int claimIfUnassigned(
            @Param("id") Long id,
            @Param("agent") User agent,
            @Param("now") LocalDateTime now);
}
