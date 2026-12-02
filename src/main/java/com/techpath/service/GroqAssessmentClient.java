package com.techpath.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techpath.model.AnalysisResult;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class GroqAssessmentClient {

    private static final URI ENDPOINT = URI.create("https://api.groq.com/openai/v1/chat/completions");
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json = new ObjectMapper();
    private final JsonNode schema;
    private final String apiKey;
    private final String model;

    public GroqAssessmentClient(@Value("${techpath.groq.api-key}") String apiKey,
                                @Value("${techpath.groq.model}") String model) throws IOException {
        this.apiKey = apiKey;
        this.model = model;
        try (var source = getClass().getResourceAsStream("/assessment-response-schema.json")) {
            schema = json.readTree(source);
        }
    }

    public AnalysisResult generate(String prompt) {
        if (apiKey.isBlank()) {
            throw unavailable();
        }
        var body = Map.of(
            "model", model,
            "messages", List.of(Map.of("role", "user", "content", prompt)),
            "reasoning_effort", "low",
            "max_completion_tokens", 1700,
            "response_format", Map.of("type", "json_schema", "json_schema",
                Map.of("name", "techpath_assessment", "strict", true, "schema", schema))
        );

        try {
            var request = HttpRequest.newBuilder(ENDPOINT)
                .timeout(Duration.ofSeconds(25))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw unavailable();
            }
            var choice = json.readTree(response.body()).path("choices").path(0);
            var content = choice.path("message").path("content");
            if (!choice.path("finish_reason").asText().equals("stop") || !content.isTextual()) {
                throw unavailable();
            }
            return json.readValue(content.textValue(), AnalysisResult.class);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (IOException ex) {
            throw unavailable();
        }
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
            "The assessment provider is temporarily unavailable. Your answers are ready to retry.");
    }
}
