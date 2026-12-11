package com.aditya.supporthub.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    private MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI(path);
        return request;
    }

    @Test
    void aFailedLoginIsAnUnauthorizedResponseNotAServerError() {
        ResponseEntity<ErrorResponse> response = handler.handleInvalidCredentialsException(
                new InvalidCredentialsException("Invalid email or password"),
                request("/api/auth/login"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody().getStatus()).isEqualTo(401);
        assertThat(response.getBody().getMessage()).isEqualTo("Invalid email or password");
        assertThat(response.getBody().getPath()).isEqualTo("/api/auth/login");
    }

    @Test
    void aConflictIsA409() {
        ResponseEntity<ErrorResponse> response = handler.handleConflictException(
                new ConflictException("This ticket is already assigned to another agent"),
                request("/api/tickets/5/claim"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().getMessage())
                .isEqualTo("This ticket is already assigned to another agent");
    }

    @Test
    void anInvalidArgumentIsA400() {
        ResponseEntity<ErrorResponse> response = handler.handleIllegalArgumentException(
                new IllegalArgumentException("The selected user is not an Agent"),
                request("/api/tickets/5/assign/9"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getMessage()).isEqualTo("The selected user is not an Agent");
    }

    @Test
    void aForbiddenActionIsA403() {
        ResponseEntity<ErrorResponse> response = handler.handleForbiddenException(
                new ForbiddenException("Claim this ticket before modifying it"),
                request("/api/tickets/5/status"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void aMissingResourceIsA404() {
        ResponseEntity<ErrorResponse> response = handler.handleResourceNotFoundException(
                new ResourceNotFoundException("Ticket not found with id: 99"),
                request("/api/tickets/99"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
