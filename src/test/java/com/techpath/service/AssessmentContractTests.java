package com.techpath.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techpath.model.AnalysisResult;
import com.techpath.model.AssessmentRequest;
import com.techpath.repository.AssessmentRepository;
import com.techpath.security.JwtUtil;
import com.techpath.util.CareerCatalog;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class AssessmentContractTests {

    @Test
    void validatesQuestionnaireAndUsesOnlyServerAuthoredText() throws Exception {
        var questionnaire = new AssessmentQuestionnaire();
        var request = selections(0);
        assertTrue(questionnaire.describe(request).contains("Strongly disagree"));
        var spoofedAnswers = new ArrayList<>(request.answers());
        spoofedAnswers.set(0, new AssessmentRequest.Selection(1, "2a"));

        assertEquals(400, assertThrows(ResponseStatusException.class, () ->
            questionnaire.describe(new AssessmentRequest(request.yearLevel(), true, spoofedAnswers)))
            .getStatusCode().value());
        assertThrows(ResponseStatusException.class, () ->
            questionnaire.describe(new AssessmentRequest(request.yearLevel(), false, request.answers())));
    }

    @Test
    void rejectsInvalidReportsAndEnrichesValidOnesFromCatalog() {
        var result = AssessmentService.validateAndEnrich(report());
        assertEquals(86, result.getRecommendations().get(0).getMatchPercentage());
        assertEquals(CareerCatalog.getByTitle(result.getRecommendations().get(0).getTitle()).salaryMetro(),
            result.getRecommendations().get(0).getAvgSalaryMetro());

        var duplicate = report();
        duplicate.getRecommendations().get(1).setTitle(duplicate.getRecommendations().get(0).getTitle());
        assertEquals(502, assertThrows(ResponseStatusException.class, () ->
            AssessmentService.validateAndEnrich(duplicate)).getStatusCode().value());

        var outOfRange = report();
        outOfRange.getRecommendations().get(0).setMatchPercentage(101);
        assertThrows(ResponseStatusException.class, () -> AssessmentService.validateAndEnrich(outOfRange));
    }

    @Test
    void invalidProviderResponseDoesNotCreateAnAssessment() throws Exception {
        var repository = mock(AssessmentRepository.class);
        var provider = mock(AssessmentModelClient.class);
        when(provider.generateWithGroq(anyString())).thenReturn(new AnalysisResult());
        var service = new AssessmentService(repository, new AssessmentQuestionnaire(), provider);

        assertThrows(ResponseStatusException.class, () -> service.processAssessment(1, selections(3)));
        verifyNoInteractions(repository);
        assertEquals(429, assertThrows(ResponseStatusException.class, () ->
            service.processAssessment(1, selections(3))).getStatusCode().value());
    }

    @Test
    void aValidGeminiReportUsesOnlyThePrimaryProvider() throws Exception {
        var provider = mock(AssessmentModelClient.class);
        when(provider.geminiConfigured()).thenReturn(true);
        when(provider.generateWithGemini(anyString())).thenReturn(report());
        var service = new AssessmentService(mock(AssessmentRepository.class), new AssessmentQuestionnaire(), provider);

        assertEquals(3, service.analyze("Synthetic questionnaire").getRecommendations().size());
        verify(provider).generateWithGemini(anyString());
        verify(provider, never()).generateWithGroq(anyString());
    }

    @Test
    void fallsBackToGroqAfterAGeminiErrorOrInvalidReport() throws Exception {
        var provider = mock(AssessmentModelClient.class);
        when(provider.geminiConfigured()).thenReturn(true);
        when(provider.generateWithGemini(anyString()))
            .thenThrow(new ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE))
            .thenReturn(new AnalysisResult());
        when(provider.generateWithGroq(anyString())).thenReturn(report(), report());
        var service = new AssessmentService(mock(AssessmentRepository.class), new AssessmentQuestionnaire(), provider);

        String prompt = "Synthetic questionnaire";
        assertEquals(3, service.analyze(prompt).getRecommendations().size());
        assertEquals(3, service.analyze(prompt).getRecommendations().size());
        var sequence = inOrder(provider);
        for (int invocation = 0; invocation < 2; invocation++) {
            sequence.verify(provider).generateWithGemini(anyString());
            sequence.verify(provider).generateWithGroq(anyString());
        }
    }

    @Test
    void geminiParserUsesAnswerPartsAndRejectsTruncatedResponses() throws Exception {
        var json = new ObjectMapper();
        var candidate = json.createObjectNode().put("finishReason", "STOP");
        var parts = candidate.putObject("content").putArray("parts");
        parts.addObject().put("thought", true).put("text", "Internal reasoning");
        String reportJson = json.writeValueAsString(report());
        parts.addObject().put("text", reportJson.substring(0, 15));
        parts.addObject().put("text", reportJson.substring(15));

        var provider = new AssessmentModelClient("", "gemini-3.5-flash-lite", "", "openai/gpt-oss-120b");
        assertEquals("Explore practical IT roles.", provider.parseGemini(candidate).getSummary());
        candidate.put("finishReason", "MAX_TOKENS");
        assertThrows(ResponseStatusException.class, () -> provider.parseGemini(candidate));
    }

    @Test
    void aNewInstanceCanVerifyATokenSignedWithTheSameSecret() {
        String fixtureSecret = java.util.Base64.getEncoder().encodeToString(new byte[32]);
        assertEquals(12L, new JwtUtil(fixtureSecret).validateToken(new JwtUtil(fixtureSecret).generateToken(12)));
    }

    static AssessmentRequest selections(int caseNumber) throws IOException {
        var mapper = new ObjectMapper();
        try (var source = AssessmentQuestionnaire.class.getResourceAsStream("/questionnaire.json")) {
            var catalog = mapper.readValue(source, AssessmentQuestionnaire.Questionnaire.class);
            List<AssessmentRequest.Selection> selections = catalog.questions().stream().map(question -> {
                int option = switch (caseNumber) {
                    case 0 -> 0;
                    case 1 -> 2;
                    case 2 -> question.id() % 2 == 0 ? 4 : 1;
                    case 3 -> question.id() % 5;
                    case 4 -> 4;
                    default -> (question.id() * 3) % 5;
                };
                return new AssessmentRequest.Selection(question.id(), question.options().get(option).id());
            }).toList();
            return new AssessmentRequest(catalog.yearLevels().get(caseNumber), true, selections);
        }
    }

    static AnalysisResult report() {
        try {
            return new ObjectMapper().readValue("""
                {
                  "summary":"Explore practical IT roles.",
                  "unfairAdvantage":{"title":"Curiosity","description":"Try several role exercises."},
                  "roadblockAnalysis":{"roadblock":"Limited practice","potentialOutcome":"Start with a short exercise."},
                  "recommendations":[
                    {"title":"Junior QA Tester / QA Engineer","matchPercentage":72,"description":"Test software.","reasoning":"Structured tasks appeal to you.","skillsNeeded":["Testing"]},
                    {"title":"Junior Data Analyst","matchPercentage":86,"description":"Explore data.","reasoning":"You enjoy patterns.","skillsNeeded":["SQL"]},
                    {"title":"Junior Web Developer","matchPercentage":75,"description":"Build websites.","reasoning":"You enjoy creating things.","skillsNeeded":["HTML"]}
                  ]
                }
                """, AnalysisResult.class);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }
}
