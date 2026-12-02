package com.techpath.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class AssessmentModelClient {

    private static final Logger log = LoggerFactory.getLogger(AssessmentModelClient.class);
    private static final URI GROQ_ENDPOINT = URI.create("https://api.groq.com/openai/v1/chat/completions");
    private static final String GEMINI_ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models/";

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json = new ObjectMapper();
    private final JsonNode schema;
    private final String geminiApiKey;
    private final String geminiModel;
    private final String groqApiKey;
    private final String groqModel;

    public AssessmentModelClient(@Value("${techpath.gemini.api-key}") String geminiApiKey,
                                 @Value("${techpath.gemini.model}") String geminiModel,
                                 @Value("${techpath.groq.api-key}") String groqApiKey,
                                 @Value("${techpath.groq.model}") String groqModel) throws IOException {
        this.geminiApiKey = geminiApiKey.strip();
        this.geminiModel = geminiModel.strip();
        this.groqApiKey = groqApiKey.strip();
        this.groqModel = groqModel.strip();
        try (var source = getClass().getResourceAsStream("/assessment-response-schema.json")) {
            schema = json.readTree(source);
        }
    }

    public boolean geminiConfigured() {
        return !geminiApiKey.isBlank();
    }

    public AnalysisResult generateWithGemini(String prompt) {
        if (!geminiModel.matches("[a-zA-Z0-9._-]+")) {
            throw unavailable("Gemini", "invalid model identifier");
        }

        URI endpoint = URI.create(GEMINI_ENDPOINT + geminiModel + ":generateContent");
        var body = Map.of(
            "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", prompt)))),
            "generationConfig", Map.of("responseMimeType", "application/json",
                "responseJsonSchema", schema, "maxOutputTokens", 2400)
        );
        JsonNode candidate = post("Gemini", endpoint, "x-goog-api-key", geminiApiKey, body)
            .path("candidates").path(0);
        return parseGemini(candidate);
    }

    AnalysisResult parseGemini(JsonNode candidate) {
        if (!candidate.path("finishReason").asText().equals("STOP")) {
            throw unavailable("Gemini", "incomplete response");
        }

        StringBuilder content = new StringBuilder();
        for (JsonNode part : candidate.path("content").path("parts")) {
            if (!part.path("thought").asBoolean() && part.path("text").isTextual()) {
                content.append(part.path("text").textValue());
            }
        }
        return parseReport("Gemini", content.toString());
    }

    public AnalysisResult generateWithGroq(String prompt) {
        if (groqApiKey.isBlank()) {
            throw unavailable("Groq", "missing API key");
        }
        var body = Map.of(
            "model", groqModel,
            "messages", List.of(Map.of("role", "user", "content", prompt)),
            "reasoning_effort", "low",
            "max_completion_tokens", 1700,
            "response_format", Map.of("type", "json_schema", "json_schema",
                Map.of("name", "techpath_assessment", "strict", true, "schema", schema))
        );
        JsonNode choice = post("Groq", GROQ_ENDPOINT, "Authorization", "Bearer " + groqApiKey, body)
            .path("choices").path(0);
        JsonNode content = choice.path("message").path("content");
        if (!choice.path("finish_reason").asText().equals("stop") || !content.isTextual()) {
            throw unavailable("Groq", "incomplete response");
        }
        return parseReport("Groq", content.textValue());
    }

    private JsonNode post(String provider, URI endpoint, String header, String authorization, Map<String, ?> body) {
        try {
            var request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(25))
                .header("Content-Type", "application/json")
                .header(header, authorization)
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw unavailable(provider, "HTTP " + response.statusCode());
            }
            JsonNode responseBody = json.readTree(response.body());
            if (responseBody == null || !responseBody.isObject()) {
                throw unavailable(provider, "invalid response");
            }
            return responseBody;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw unavailable(provider, "interrupted");
        } catch (IOException ex) {
            throw unavailable(provider, ex.getClass().getSimpleName());
        }
    }

    private AnalysisResult parseReport(String provider, String content) {
        try {
            return json.readerFor(AnalysisResult.class)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(content);
        } catch (IOException ex) {
            throw unavailable(provider, "invalid report JSON");
        }
    }

    private static ResponseStatusException unavailable(String provider, String reason) {
        log.warn("{} assessment request failed ({})", provider, reason);
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
            "The assessment provider is temporarily unavailable. Your answers are ready to retry.");
    }
}
