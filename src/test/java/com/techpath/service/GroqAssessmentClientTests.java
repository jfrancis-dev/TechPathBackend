package com.techpath.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

/** Uses a local fake server, so these tests never reach Groq. */
class GroqAssessmentClientTests {

    private record Reply(int status, String body) {}

    private static final Reply INVALID_JSON = new Reply(400, "{\"error\":{\"code\":\"json_validate_failed\"}}");

    private final List<Reply> replies = new ArrayList<>();
    private final List<String> requests = new ArrayList<>();
    private HttpServer server;
    private GroqAssessmentClient client;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            var reply = replies.remove(0);
            byte[] body = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(reply.status(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        client = new GroqAssessmentClient("fake-key", "fake-model",
            URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/"));
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void retriesOnceWhenTheModelBreaksTheSchema() throws Exception {
        replies.addAll(List.of(INVALID_JSON, success()));
        assertEquals("Fixture", client.generate("prompt").getSummary());
        assertEquals(2, requests.size());
        assertEquals(requests.get(0), requests.get(1));
    }

    @Test
    void givesUpAfterOneRetry() {
        replies.addAll(List.of(INVALID_JSON, INVALID_JSON, INVALID_JSON));
        assertUnavailable();
        assertEquals(2, requests.size());
    }

    @Test
    void doesNotRetryOtherErrors() {
        for (var reply : List.of(new Reply(400, "{\"error\":{\"code\":\"invalid_api_key\"}}"),
            new Reply(400, "not json"), new Reply(429, "{}"), new Reply(500, "{}"))) {
            requests.clear();
            replies.clear();
            replies.addAll(List.of(reply, reply));
            assertUnavailable();
            assertEquals(1, requests.size(), reply.toString());
        }
    }

    private void assertUnavailable() {
        assertEquals(503, assertThrows(ResponseStatusException.class, () -> client.generate("prompt"))
            .getStatusCode().value());
    }

    private static Reply success() throws IOException {
        return new Reply(200, new ObjectMapper().writeValueAsString(Map.of("choices", List.of(
            Map.of("finish_reason", "stop", "message", Map.of("content", "{\"summary\":\"Fixture\"}"))))));
    }
}
