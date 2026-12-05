package com.aditya.supporthub.service;

import java.time.Duration;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import com.aditya.supporthub.dto.AiAnalysisRequest;
import com.aditya.supporthub.dto.AiAnalysisResponse;

@Service
public class AiClient {

    private static final Logger log = LoggerFactory.getLogger(AiClient.class);

    private final RestClient restClient;

    public AiClient(
            @Value("${app.ai.base-url}") String baseUrl,
            @Value("${app.ai.timeout-ms:5000}") int timeoutMs) {

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(timeoutMs));
        factory.setReadTimeout(Duration.ofMillis(timeoutMs));

        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
    }

    public Optional<AiAnalysisResponse> analyze(String title, String description) {
        try {
            AiAnalysisResponse response = restClient.post()
                    .uri("/analyze")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new AiAnalysisRequest(title, description))
                    .retrieve()
                    .body(AiAnalysisResponse.class);

            return Optional.ofNullable(response);

        } catch (Exception e) {
            // AI is a helper, never a reason to reject a customer's ticket
            log.warn("AI service unavailable, continuing without AI: {}", e.getMessage());
            return Optional.empty();
        }
    }
}