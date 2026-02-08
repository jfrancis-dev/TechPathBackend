package com.techpath.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techpath.model.*;
import com.techpath.repository.AssessmentRepository;
import com.techpath.util.CareerCatalog;
import com.techpath.util.CareerProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AssessmentService {

    private final AssessmentRepository assessmentRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RestTemplate restTemplate = new RestTemplate();

    @Value("${groq.api.key}")
    private String groqApiKey;

    @Value("${gemini.api.key}")
    private String geminiApiKey;

    private static final String GROQ_URL = "https://api.groq.com/openai/v1/chat/completions";
    private static final String GEMINI_URL =
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-3-flash-preview:generateContent";

    /**
     * Process an assessment, call AI, save the result to MySQL, and return the assessment ID.
     */
    public String processAssessment(AssessmentRequest request) {
        try {
            String prompt = buildMentorPrompt(request);

            // Try Gemini first, fallback to Groq
            String aiResponse;
            try {
                aiResponse = callGemini(prompt);
            } catch (Exception e) {
                System.out.println("Gemini failed, falling back to Groq: " + e.getMessage());
                aiResponse = callGroq(prompt);
            }

            // Clean AI response if it contains markdown code blocks
            String cleanedResponse = aiResponse.replaceAll("```json", "").replaceAll("```", "").trim();
            AnalysisResult result = objectMapper.readValue(cleanedResponse, AnalysisResult.class);

            // HARD FILTER — only allowed careers, add salary & difficulty info
            result.setRecommendations(
                result.getRecommendations().stream()
                    .filter(r -> CareerCatalog.isAllowedCareer(r.getTitle()))
                    .map(r -> {
                        CareerProfile profile = CareerCatalog.getByTitle(r.getTitle());
                        r.setAvgSalaryMetro(profile.salaryMetro());
                        r.setAvgSalaryProvince(profile.salaryProvince());
                        r.setDifficulty(profile.difficulty());
                        return r;
                    })
                    .sorted(Comparator.comparingInt(CareerRecommendation::getMatchPercentage).reversed())
                    .limit(3)
                    .collect(Collectors.toList())
            );

            // Save to MySQL
            Assessment assessment = new Assessment();
            assessment.setUserId(request.getProfile().getUserId()); // link to logged-in user
            assessment.setAnalysisResult(result);
            assessment.setCreatedAt(LocalDateTime.now());

            assessmentRepository.save(assessment);

            return assessment.getId().toString();
        } catch (Exception e) {
            throw new RuntimeException("Assessment processing failed", e);
        }
    }

    /**
     * Fetch the most recent assessment for a specific user.
     */
    public Assessment getLatestAssessment(Long userId) {
        try {
            // Fetch assessments for user, sorted by date descending
            List<Assessment> assessments = assessmentRepository.findByUserIdOrderByCreatedAtDesc(userId);

            if (assessments.isEmpty()) {
                return null;
            }

            // Return the full entity
            return assessments.get(0);
        } catch (Exception e) {
            throw new RuntimeException("Failed to retrieve latest result: " + e.getMessage(), e);
        }
    }

    /**
     * Fetch an assessment by its ID.
     */
    public AnalysisResult getResult(String id) {
        try {
            Long assessmentId = Long.parseLong(id);
            Assessment assessment = assessmentRepository.findById(assessmentId)
                .orElseThrow(() -> new RuntimeException("Assessment not found"));

            return convertToAnalysisResult(assessment.getAnalysisResult());
        } catch (Exception e) {
            throw new RuntimeException("Failed to retrieve result: " + e.getMessage(), e);
        }
    }

    /**
     * Helper to handle JPA/Jackson conversion logic.
     */
    private AnalysisResult convertToAnalysisResult(Object rawResult) {
        if (rawResult == null) return null;
        if (rawResult instanceof AnalysisResult) return (AnalysisResult) rawResult;
        return objectMapper.convertValue(rawResult, AnalysisResult.class);
    }

    /* ---------------- PROMPT, GEMINI, and GROQ methods (Omitted for brevity, unchanged) ---------------- */
    private String buildMentorPrompt(AssessmentRequest request) {
        String answers = request.getAnswers().stream()
            .map(a -> "Q: " + a.getQuestionText() + " → " + a.getSelectedOptionText())
            .collect(Collectors.joining("\n"));

        String careers = CareerCatalog.ENTRY_LEVEL_CAREERS.stream()
            .map(c -> "- " + c.title())
            .collect(Collectors.joining("\n"));

        return """
        You are a warm, encouraging, and realistic Career Mentor for IT students in the Philippines.

        STUDENT PROFILE:
        - Name: %s
        - Status: %s

        TASK:
        Analyze the student's answers and recommend the **top 3 IT career paths** from the allowed list.

        TONE AND STYLE GUIDE:
        - Write naturally, like a supportive kuya/ate. Avoid corporate or robotic phrasing.
        - Be honest but uplifting about the challenges in the PH tech job market.
        - NEVER use underscores or technical variable names in output.
        - Occasionally address the student by name.

        CRITICAL ANALYSIS LOGIC:
        1. If a student shows high interest but low confidence, suggest supportive roles to build momentum.
        2. Match personality traits to roles:
           - Creative + Detail-oriented -> Web Development / Frontend
           - Logical + Independent -> Backend / Data
           - Helpful + Communicative -> Support / Networking
        3. Assign **matchPercentage (0-100)** based on alignment of interest, skills, and personality. Top 3 highest percentages should be returned.

        RULES (STRICT):
        - Only recommend careers from the allowed list.
        - Sort recommendations by **matchPercentage descending**.
        - Include **only top 3 recommendations**.
        - Do not invent careers or exaggerate skills.
        - Strictly output **JSON only**, no explanations outside the JSON.

        ALLOWED CAREERS:
        %s

        REQUIRED OUTPUT (STRICT JSON):
        {
          "summary": "...",
          "unfairAdvantage": { "title": "...", "description": "..." },
          "roadblockAnalysis": { "roadblock": "...", "potentialOutcome": "..." },
          "recommendations": [
            {
              "title": "...",
              "matchPercentage": 0-100,
              "description": "...",
              "reasoning": "...",
              "skillsNeeded": ["..."]
            }
          ]
        }

        STUDENT ANSWERS:
        %s
        """.formatted(
            request.getProfile().getName(),
            request.getProfile().getYearLevel(),
            careers,
            answers
        );
    }

    private String callGemini(String prompt) {
        Map<String, Object> part = Map.of("text", prompt);
        Map<String, Object> content = Map.of("parts", List.of(part));
        Map<String, Object> body = Map.of("contents", List.of(content));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("x-goog-api-key", geminiApiKey);

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
        ResponseEntity<Map> response = restTemplate.postForEntity(GEMINI_URL, entity, Map.class);

        if (response.getStatusCode() != HttpStatus.OK || response.getBody() == null) {
            throw new RuntimeException("Gemini API returned error: " + response.getStatusCode());
        }

        Map<String, Object> responseBody = response.getBody();
        Object candidatesObj = responseBody.get("candidates");
        if (!(candidatesObj instanceof List<?> candidates) || candidates.isEmpty()) {
            throw new RuntimeException("No candidates returned from Gemini");
        }

        Object firstCandidate = candidates.get(0);
        if (!(firstCandidate instanceof Map<?, ?> candidateMap)) {
            throw new RuntimeException("Invalid candidate format");
        }

        Object contentObj = candidateMap.get("content");
        if (!(contentObj instanceof Map<?, ?> contentMap)) {
            throw new RuntimeException("Invalid content format in Gemini candidate");
        }

        Object partsObj = contentMap.get("parts");
        if (!(partsObj instanceof List<?> parts) || parts.isEmpty()) {
            throw new RuntimeException("No parts in Gemini content");
        }

        StringBuilder resultText = new StringBuilder();
        for (Object partObj : parts) {
            if (partObj instanceof Map<?, ?> partMap) {
                Object text = partMap.get("text");
                if (text != null) {
                    resultText.append(text.toString());
                }
            }
        }

        String result = resultText.toString().trim();
        if (result.isEmpty()) {
            throw new RuntimeException("Gemini returned empty content");
        }

        return result;
    }

    private String callGroq(String prompt) {
        Map<String, Object> body = Map.of(
            "model", "openai/gpt-oss-120b",
            "messages", List.of(Map.of("role", "user", "content", prompt)),
            "temperature", 0.7
        );

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(groqApiKey);

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
        ResponseEntity<Map> response = restTemplate.postForEntity(GROQ_URL, entity, Map.class);

        List<Map<String, Object>> choices = (List<Map<String, Object>>) response.getBody().get("choices");
        Map<String, Object> firstChoice = choices.get(0);
        Map<String, Object> message = (Map<String, Object>) firstChoice.get("message");
        return (String) message.get("content");
    }
}
