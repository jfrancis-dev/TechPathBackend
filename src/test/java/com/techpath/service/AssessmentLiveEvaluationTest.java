package com.techpath.service;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "techpath.liveEval", matches = "true")
class AssessmentLiveEvaluationTest {

    @Test
    void measuresLiveOutputContractAcrossSyntheticQuestionnaires() throws Exception {
        String apiKey = System.getenv("GROQ_API_KEY");
        assertTrue(apiKey != null && !apiKey.isBlank(), "Set GROQ_API_KEY for the explicit live evaluation.");
        String model = System.getenv().getOrDefault("GROQ_MODEL", "openai/gpt-oss-120b");
        String geminiKey = System.getenv().getOrDefault("GEMINI_API_KEY", "");
        String geminiModel = System.getenv().getOrDefault("GEMINI_MODEL", "gemini-3.5-flash-lite");
        var questionnaire = new AssessmentQuestionnaire();
        var evaluator = new AssessmentService(null, questionnaire, new AssessmentModelClient(geminiKey, geminiModel, apiKey, model));
        int passed = 0;
        long totalMs = 0;

        for (int i = 0; i < 6; i++) {
            long started = System.nanoTime();
            String outcome;
            try {
                evaluator.analyze(questionnaire.describe(AssessmentContractTests.selections(i)));
                passed++;
                outcome = "valid";
            } catch (ResponseStatusException error) {
                outcome = "HTTP " + error.getStatusCode().value();
            }
            long latency = Duration.ofNanos(System.nanoTime() - started).toMillis();
            totalMs += latency;
            System.out.printf("Synthetic case %d: %s (%d ms)%n", i + 1, outcome, latency);
            if (i < 5) Thread.sleep(15_000L); // Keep the opt-in run under the provider's token-per-minute quota.
        }

        String evaluationPath = geminiKey.isBlank() ? model : geminiModel + " then " + model;
        System.out.printf("Configured providers %s: %d/6 valid, %d failures, mean latency %d ms%n",
            evaluationPath, passed, 6 - passed, totalMs / 6);
        assertEquals(6, passed, "Every live report must pass the same output contract as the application.");
    }
}
