package com.aditya.supporthub.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.aditya.supporthub.dto.AiAnalysisResponse;
import com.sun.net.httpserver.HttpServer;

/**
 * Tests AiClient against a tiny local HTTP server, so no real AI service
 * (and no mocking framework) is needed.
 */
class AiClientTest {

    private static final String VALID_JSON =
            "{\"category\":\"BILLING\",\"priority\":\"HIGH\","
            + "\"sentiment\":\"NEGATIVE\",\"reply\":\"We are checking your payment.\","
            + "\"escalate\":false,\"confidence\":0.8}";

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    // Starts a server that answers POST /analyze and returns its port
    private int startServer(int status, String body, long delayMillis,
                            AtomicReference<String> receivedBody) throws IOException {

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        server.createContext("/analyze", exchange -> {
            try {
                if (receivedBody != null) {
                    receivedBody.set(new String(
                            exchange.getRequestBody().readAllBytes(),
                            StandardCharsets.UTF_8));
                }

                if (delayMillis > 0) {
                    Thread.sleep(delayMillis);
                }

                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);

                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            } catch (IOException | InterruptedException ignored) {
                // The client may already have given up (timeout test)
            } finally {
                exchange.close();
            }
        });

        server.start();
        return server.getAddress().getPort();
    }

    private AiClient clientFor(int port, int timeoutMillis) {
        return new AiClient("http://127.0.0.1:" + port, timeoutMillis);
    }

    @Test
    void returnsTheAnalysisWhenTheServiceAnswers() throws IOException {
        int port = startServer(200, VALID_JSON, 0, null);

        Optional<AiAnalysisResponse> result =
                clientFor(port, 2000).analyze("Payment failed", "Money was deducted");

        assertThat(result).isPresent();
        assertThat(result.get().category()).isEqualTo("BILLING");
        assertThat(result.get().priority()).isEqualTo("HIGH");
        assertThat(result.get().sentiment()).isEqualTo("NEGATIVE");
        assertThat(result.get().reply()).isEqualTo("We are checking your payment.");
        assertThat(result.get().escalate()).isFalse();
        assertThat(result.get().confidence()).isEqualTo(0.8);
    }

    @Test
    void sendsTitleAndDescriptionAsJson() throws IOException {
        AtomicReference<String> received = new AtomicReference<>();
        int port = startServer(200, VALID_JSON, 0, received);

        clientFor(port, 2000).analyze("Payment failed", "Money was deducted");

        assertThat(received.get()).contains("\"title\":\"Payment failed\"");
        assertThat(received.get()).contains("\"description\":\"Money was deducted\"");
    }

    @Test
    void returnsEmptyWhenTheServiceReturnsAServerError() throws IOException {
        int port = startServer(500, "{\"detail\":\"boom\"}", 0, null);

        assertThat(clientFor(port, 2000).analyze("t", "d")).isEmpty();
    }

    @Test
    void returnsEmptyWhenTheServiceRejectsTheRequest() throws IOException {
        int port = startServer(422, "{\"detail\":\"invalid\"}", 0, null);

        assertThat(clientFor(port, 2000).analyze("t", "d")).isEmpty();
    }

    @Test
    void returnsEmptyWhenTheServiceIsNotRunning() throws IOException {
        // Find a free port and close it, so nothing is listening there
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }

        assertThat(clientFor(closedPort, 500).analyze("t", "d")).isEmpty();
    }

    @Test
    void returnsEmptyWhenTheServiceIsTooSlow() throws IOException {
        int port = startServer(200, VALID_JSON, 2000, null);

        long start = System.nanoTime();
        Optional<AiAnalysisResponse> result = clientFor(port, 300).analyze("t", "d");
        long elapsedMillis = (System.nanoTime() - start) / 1_000_000;

        assertThat(result).isEmpty();
        assertThat(elapsedMillis).isLessThan(1800); // gave up before the server answered
    }

    @Test
    void returnsEmptyWhenTheResponseIsNotValidJson() throws IOException {
        int port = startServer(200, "this is not json", 0, null);

        assertThat(clientFor(port, 2000).analyze("t", "d")).isEmpty();
    }
}
