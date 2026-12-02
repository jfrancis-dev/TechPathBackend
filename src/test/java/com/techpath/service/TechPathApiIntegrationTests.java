package com.techpath.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named = "DB_URL", matches = "jdbc:postgresql:.*")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "techpath.allowed-origin=https://techpath.example",
    "techpath.jwt-secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
class TechPathApiIntegrationTests {

    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newHttpClient();

    @Value("${local.server.port}")
    private int port;

    @MockitoBean
    private AssessmentModelClient provider;

    @Test
    void registrationLoginSubmissionHistoryAndOwnershipUseRealPostgres() throws Exception {
        when(provider.generateWithGroq(anyString())).thenReturn(AssessmentContractTests.report());

        assertEquals(200, send("GET", "/actuator/health/readiness", null, null).statusCode());
        assertEquals(401, send("GET", "/api/assessments/latest", null, null).statusCode());
        assertEquals(401, send("GET", "/api/assessments/latest", "invalid", null).statusCode());
        var preflight = http.send(HttpRequest.newBuilder(uri("/api/assessments"))
            .header("Origin", "https://techpath.example").header("Access-Control-Request-Method", "POST")
            .header("Access-Control-Request-Headers", "authorization,content-type")
            .method("OPTIONS", HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, preflight.statusCode());
        assertEquals("https://techpath.example", preflight.headers().firstValue("Access-Control-Allow-Origin").orElseThrow());

        var first = register();
        var second = register();
        String token = first.get("token").asText();
        String otherToken = second.get("token").asText();
        assertEquals(204, send("GET", "/api/assessments/latest", token, null).statusCode());
        assertEquals(200, send("POST", "/api/auth/login", null, Map.of(
            "email", first.get("email").asText(), "password", "LocalTestOnly123!"
        )).statusCode());

        var submission = send("POST", "/api/assessments", token, AssessmentContractTests.selections(3));
        assertEquals(200, submission.statusCode(), submission.body());
        String reportId = json.readTree(submission.body()).get("sessionId").asText();
        var own = send("GET", "/api/assessments/" + reportId, token, null);
        assertEquals(200, own.statusCode(), own.body());
        assertEquals(3, json.readTree(own.body()).get("recommendations").size());
        assertEquals(404, send("GET", "/api/assessments/" + reportId, otherToken, null).statusCode());
        assertEquals(204, send("GET", "/api/assessments/latest?userId=" + first.get("id").asLong(), otherToken, null).statusCode());

        var latest = send("GET", "/api/assessments/latest", token, null);
        assertEquals(200, latest.statusCode());
        assertEquals(reportId, json.readTree(latest.body()).get("id").asText());
        verify(provider).generateWithGroq(argThat(prompt -> !prompt.contains("test-user-") && !prompt.contains("PrivateName")));
    }

    private JsonNode register() throws Exception {
        var response = send("POST", "/api/auth/register", null, Map.of(
            "email", "test-user-" + UUID.randomUUID() + "@example.invalid",
            "password", "LocalTestOnly123!", "firstName", "PrivateName", "lastName", "Fixture"
        ));
        assertEquals(200, response.statusCode(), response.body());
        return json.readTree(response.body());
    }

    private HttpResponse<String> send(String method, String path, String token, Object body) throws Exception {
        var request = HttpRequest.newBuilder(uri(path));
        if (token != null) request.header("Authorization", "Bearer " + token);
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        if (body != null) request.header("Content-Type", "application/json");
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
