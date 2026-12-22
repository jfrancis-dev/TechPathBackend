package com.techpath.service;

import com.techpath.model.AnalysisResult;
import com.techpath.model.Assessment;
import com.techpath.model.AssessmentRequest;
import com.techpath.model.CareerRecommendation;
import com.techpath.repository.AssessmentRepository;
import com.techpath.util.CareerCatalog;
import com.techpath.util.CareerProfile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AssessmentService {

    private static final Duration SUBMISSION_COOLDOWN = Duration.ofMinutes(2);
    private static final int MAX_TRACKED_USERS = 10_000;

    private final AssessmentRepository assessments;
    private final AssessmentQuestionnaire questionnaire;
    private final GroqAssessmentClient provider;
    private final String promptTemplate;
    private final Semaphore generationSlots = new Semaphore(2);
    private final Map<Long, Instant> nextSubmission = new HashMap<>();

    public AssessmentService(AssessmentRepository assessments, AssessmentQuestionnaire questionnaire,
                             GroqAssessmentClient provider) throws IOException {
        this.assessments = assessments;
        this.questionnaire = questionnaire;
        this.provider = provider;
        this.promptTemplate = loadPromptTemplate();
    }

    public String processAssessment(long userId, AssessmentRequest request) {
        String answers = questionnaire.describe(request);
        if (!generationSlots.tryAcquire()) {
            throw limited();
        }
        try {
            reserveSubmission(userId);
            AnalysisResult result = analyze(answers);
            var assessment = new Assessment();
            assessment.setUserId(userId);
            assessment.setAnalysisResult(result);
            return assessments.save(assessment).getId().toString();
        } finally {
            generationSlots.release();
        }
    }

    public Optional<Assessment> getLatestAssessment(long userId) {
        return assessments.findFirstByUserIdOrderByCreatedAtDescIdDesc(userId);
    }

    public AnalysisResult getResult(long userId, long assessmentId) {
        return assessments.findByIdAndUserId(assessmentId, userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Assessment not found."))
            .getAnalysisResult();
    }

    AnalysisResult analyze(String answers) {
        AnalysisResult result = provider.generate(promptTemplate.replace("{{answers}}", answers));
        return validateAndEnrich(result);
    }

    private static String loadPromptTemplate() throws IOException {
        String careers = CareerCatalog.ENTRY_LEVEL_CAREERS.stream()
            .map(career -> "- " + career.title() + " (skills: " + String.join(", ", career.coreSkills()) + ")")
            .collect(Collectors.joining("\n"));
        try (var source = AssessmentService.class.getResourceAsStream("/assessment-prompt.txt")) {
            // A Windows checkout may use CRLF, but the model must always receive the same LF text.
            return new String(source.readAllBytes(), StandardCharsets.UTF_8)
                .replace("\r\n", "\n")
                .replace("{{roleCatalog}}", careers);
        }
    }

    static AnalysisResult validateAndEnrich(AnalysisResult result) {
        if (result == null || !hasText(result.getSummary()) || result.getUnfairAdvantage() == null
            || !hasText(result.getUnfairAdvantage().getTitle()) || !hasText(result.getUnfairAdvantage().getDescription())
            || result.getRoadblockAnalysis() == null || !hasText(result.getRoadblockAnalysis().getRoadblock())
            || !hasText(result.getRoadblockAnalysis().getPotentialOutcome())
            || result.getRecommendations() == null || result.getRecommendations().size() != 3) {
            throw invalidReport();
        }

        var titles = new HashSet<String>();
        for (var role : result.getRecommendations()) {
            if (role != null && role.getTitle() != null) {
                // The model sometimes writes a lookalike such as U+2011 where the catalog title has a plain hyphen.
                role.setTitle(role.getTitle().replaceAll("[\\u2010-\\u2015\\u2212]", "-"));
            }
            if (role == null || !hasText(role.getTitle()) || !hasText(role.getDescription())
                || !hasText(role.getReasoning()) || role.getSkillsNeeded() == null
                || role.getSkillsNeeded().isEmpty() || !role.getSkillsNeeded().stream().allMatch(AssessmentService::hasText)
                || role.getMatchPercentage() == null || role.getMatchPercentage() < 0 || role.getMatchPercentage() > 100
                || !CareerCatalog.isAllowedCareer(role.getTitle()) || !titles.add(role.getTitle())) {
                throw invalidReport();
            }
            CareerProfile career = CareerCatalog.getByTitle(role.getTitle());
            role.setAvgSalaryMetro(career.salaryMetro());
            role.setAvgSalaryProvince(career.salaryProvince());
            role.setDifficulty(career.difficulty());
        }

        result.setRecommendations(result.getRecommendations().stream()
            .sorted(Comparator.comparingInt(CareerRecommendation::getMatchPercentage).reversed()
                .thenComparing(CareerRecommendation::getTitle))
            .toList());
        return result;
    }

    private synchronized void reserveSubmission(long userId) {
        Instant now = Instant.now();
        nextSubmission.values().removeIf(next -> !next.isAfter(now));
        if (nextSubmission.size() >= MAX_TRACKED_USERS || nextSubmission.containsKey(userId)) {
            throw limited();
        }
        nextSubmission.put(userId, now.plus(SUBMISSION_COOLDOWN));
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static ResponseStatusException limited() {
        return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
            "Assessment temporarily limited. Please try again in two minutes.");
    }

    private static ResponseStatusException invalidReport() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY,
            "The assessment provider returned an incomplete report. Your answers are ready to retry.");
    }
}
