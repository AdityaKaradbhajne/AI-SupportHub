package com.aditya.supporthub.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.aditya.supporthub.dto.LoginRequest;
import com.aditya.supporthub.dto.RegisterRequest;
import com.aditya.supporthub.entity.Role;
import com.aditya.supporthub.entity.User;
import com.aditya.supporthub.exception.ConflictException;
import com.aditya.supporthub.exception.InvalidCredentialsException;
import com.aditya.supporthub.repository.UserRepository;
import com.aditya.supporthub.security.JwtService;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userRepository, passwordEncoder, jwtService);
    }

    private RegisterRequest registerRequest(String email) {
        RegisterRequest request = new RegisterRequest();
        request.setName("Test User");
        request.setEmail(email);
        request.setPassword("Secret@123");
        return request;
    }

    private LoginRequest loginRequest(String email, String password) {
        LoginRequest request = new LoginRequest();
        request.setEmail(email);
        request.setPassword(password);
        return request;
    }

    // ---------------- register ----------------

    @Test
    void registerCreatesACustomerWithAnEncodedPassword() {
        when(userRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("Secret@123")).thenReturn("ENCODED");
        when(userRepository.save(any(User.class))).thenAnswer(call -> call.getArgument(0));

        User saved = authService.registerUser(registerRequest("new@example.com"));

        assertThat(saved.getRole()).isEqualTo(Role.CUSTOMER);
        assertThat(saved.getEmail()).isEqualTo("new@example.com");
        assertThat(saved.getPassword()).isEqualTo("ENCODED");
        assertThat(saved.getPassword()).isNotEqualTo("Secret@123");
    }

    @Test
    void registerRejectsAnEmailThatAlreadyExists() {
        when(userRepository.findByEmail("taken@example.com"))
                .thenReturn(Optional.of(new User()));

        assertThatThrownBy(() -> authService.registerUser(registerRequest("taken@example.com")))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Email is already registered");

        verify(userRepository, never()).save(any(User.class));
    }

    // ---------------- login ----------------

    @Test
    void loginReturnsATokenForCorrectCredentials() {
        User user = new User("Test User", "user@example.com", "HASH", Role.CUSTOMER);

        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Secret@123", "HASH")).thenReturn(true);
        when(jwtService.generateToken(user)).thenReturn("TOKEN");

        assertThat(authService.loginUser(loginRequest("user@example.com", "Secret@123")))
                .isEqualTo("TOKEN");
    }

    @Test
    void loginRejectsAWrongPassword() {
        User user = new User("Test User", "user@example.com", "HASH", Role.CUSTOMER);

        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong-password", "HASH")).thenReturn(false);

        assertThatThrownBy(() -> authService.loginUser(loginRequest("user@example.com", "wrong-password")))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password");

        verify(jwtService, never()).generateToken(any(User.class));
    }

    @Test
    void loginGivesTheSameMessageForAnUnknownEmail() {
        when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        // Same message as a wrong password, so nobody can find out which emails exist
        assertThatThrownBy(() -> authService.loginUser(loginRequest("ghost@example.com", "whatever123")))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password");

        verify(jwtService, never()).generateToken(any(User.class));
    }
}
